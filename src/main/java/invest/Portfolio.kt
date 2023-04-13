package invest

import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.RowMapper
import org.springframework.jdbc.datasource.DataSourceTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionTemplate
import javax.sql.DataSource

class HistoryIntegrity(message: String) : IllegalStateException(message)

class Portfolio(ds: DataSource) {
    val db = JdbcTemplate(ds)
    val tx = TransactionTemplate(DataSourceTransactionManager(ds))
    private val reader = TransactionTemplate(tx.transactionManager!!).apply {
        isReadOnly = true
        isolationLevel = TransactionDefinition.ISOLATION_REPEATABLE_READ
    }
    private data class Stamp(val head: Long, val revision: Long)
    private data class Cached(val stamp: Stamp, val book: Book)
    @Volatile private var cache: Cached? = null

    init {
        tx.executeWithoutResult {
            db.execute("""
                CREATE TABLE IF NOT EXISTS head(singleton boolean PRIMARY KEY CHECK(singleton),version bigint NOT NULL);
                INSERT INTO head VALUES(true,0) ON CONFLICT DO NOTHING;
                CREATE TABLE IF NOT EXISTS history(
                  version bigint PRIMARY KEY,day_utc text NOT NULL,side text NOT NULL,ticker text NOT NULL,
                  shares int NOT NULL,cents bigint NOT NULL,fx int NOT NULL,lot bigint NOT NULL);
                CREATE TABLE IF NOT EXISTS portfolio_revision(
                  singleton boolean PRIMARY KEY CHECK(singleton), revision bigint NOT NULL);
                INSERT INTO portfolio_revision VALUES(true,0) ON CONFLICT DO NOTHING;
                CREATE OR REPLACE FUNCTION portfolio_invalidate() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    UPDATE portfolio_revision SET revision=revision+1 WHERE singleton;
                    RETURN NULL;
                END;
                $$;
                CREATE OR REPLACE TRIGGER portfolio_changed
                    AFTER INSERT OR UPDATE OR DELETE OR TRUNCATE ON history
                    FOR EACH STATEMENT EXECUTE FUNCTION portfolio_invalidate();
            """.trimIndent())
        }
    }

    private val event = RowMapper<Event> { r, _ ->
        Event(r.getLong("version"), r.getString("day_utc"), r.getString("side"), r.getString("ticker"),
              r.getInt("shares"), r.getLong("cents"), r.getInt("fx"), r.getLong("lot"))
    }

    private fun stamp(): Stamp {
        // With a unique version key, count and both endpoints prove continuity.
        return db.query("""
            SELECT h.version, r.revision, a.n, a.first_v, a.last_v
            FROM head h CROSS JOIN portfolio_revision r CROSS JOIN
                (SELECT count(*) AS n,min(version) AS first_v,max(version) AS last_v FROM history) a
        """.trimIndent(), RowMapper { rs, _ ->
            val head = rs.getLong(1)
            if (head != rs.getLong(3) || head > 0 && (rs.getLong(4) != 0L || rs.getLong(5) != head - 1))
                throw HistoryIntegrity("History does not match head")
            Stamp(head, rs.getLong(2))
        }).singleOrNull() ?: throw HistoryIntegrity("Missing head or revision")
    }

    private fun replay(version: Long): Book {
        val book = Book()
        val events = db.query("SELECT * FROM history WHERE version < ? ORDER BY version", event, version)
        try {
            events.forEach { book.apply(it) }
        } catch (e: RuntimeException) {
            throw HistoryIntegrity("Cannot replay recorded event").also { it.initCause(e) }
        }
        if (book.version != version) throw HistoryIntegrity("Incomplete history")
        return book
    }

    // A writer may commit immediately after our snapshot. The next reader
    // compares the committed revision before reusing this private copy.
    private fun current(stamp: Stamp): Book {
        cache?.let { if (it.stamp == stamp) return it.book.snapshot() }
        val book = replay(stamp.head)
        cache = Cached(stamp, book.snapshot())
        return book
    }

    fun read(): Book = read(null)

    fun read(version: Long?): Book = reader.execute {
        val stamp = stamp()
        val target = version ?: stamp.head
        require(target in 0L..stamp.head)
        if (target == stamp.head) current(stamp) else replay(target)
    }!!

    fun history(version: Long?, before: Long?, limit: Int): Map<String, Any?> = reader.execute {
        val head = stamp().head
        val target = version ?: head
        val upper = before ?: target
        require(target in 0L..head && upper in 0L..target && limit in 1..100)
        val rows = db.query("SELECT * FROM history WHERE version < ? ORDER BY version DESC LIMIT ?",
                            event, upper, limit)
        val cursor = rows.lastOrNull()?.version?.takeIf { it > 0 }
        mapOf("version" to target, "head" to head, "events" to rows, "nextBefore" to cursor)
    }!!

    fun submit(e: Event): Map<String, Any?> = tx.execute {
        require(e.version >= 0)
        val head = db.queryForObject("SELECT version FROM head WHERE singleton FOR UPDATE", Long::class.java)
        val stamp = stamp()
        if (head != e.version) throw ConcurrentModificationException()
        val book = current(stamp)
        book.apply(e)
        db.update("INSERT INTO history VALUES(?,?,?,?,?,?,?,?)",
                  e.version,e.day,e.side,e.ticker,e.shares,e.cents,e.fx,e.lot)
        if (db.update("UPDATE head SET version=version+1 WHERE version=?", e.version) != 1)
            throw ConcurrentModificationException()
        book.state()
    }!!
}

