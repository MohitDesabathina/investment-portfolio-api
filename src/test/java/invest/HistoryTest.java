package invest;

import java.nio.file.*;
import java.util.*;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

class HistoryTest {
    static EmbeddedPostgres pg;
    static Portfolio app;
    @BeforeAll static void init() throws Exception {
        pg=Database.open(Files.createTempDirectory(Path.of("target"),"history"));
        app=new Portfolio(pg.getPostgresDatabase());
    }
    @AfterAll static void stop() throws Exception { if(pg!=null) pg.close(); }
    @BeforeEach void reset(){
        app.getDb().execute("TRUNCATE history; UPDATE head SET version=0");
        app.submit(new Event(0,"2024-01-01","BUY","SUN",5,100,10000,0));
        app.submit(mark(1,120));
    }

    private Event mark(long version,long price){
        return new Event(version,"2024-02-01","MARK","SUN",0,price,10000,0);
    }

    @Test void pinnedCursorAndAsOf() {
        var page=app.history(null,null,1);
        assertEquals(2L,page.get("version"));
        assertEquals(1L,page.get("nextBefore"));
        app.submit(mark(2,140));
        var next=app.history(2L,1L,1);
        assertEquals(3L,next.get("head"));
        assertNull(next.get("nextBefore"));
        assertEquals(0L,((Event)((List<?>)next.get("events")).getFirst()).getVersion());
        assertEquals(1000000L,app.read(0L).state().get("cash"));
        assertEquals(1000100L,app.read(2L).state().get("nav"));
        assertEquals(1000200L,app.read().state().get("nav"));
        assertThrows(IllegalArgumentException.class,()->app.read(-1L));
        assertThrows(IllegalArgumentException.class,()->app.read(4L));
        assertThrows(IllegalArgumentException.class,()->app.history(1L,2L,20));
        assertThrows(IllegalArgumentException.class,()->app.history(null,null,101));
    }

    @Test void immutableSnapshotAndRevision() {
        app.read().getLots().clear();
        assertEquals(1,app.read().getLots().size());
        app.getDb().update("UPDATE history SET cents=130 WHERE version=1");
        assertEquals(1000150L,app.read().state().get("nav"));
        assertThrows(IllegalArgumentException.class,()->app.submit(mark(2,0)));
        assertEquals(2L,app.read().getVersion());
    }

    @Test void missingHistoryBlocksReadsAndWrites() {
        app.getDb().update("DELETE FROM history WHERE version=0");
        assertThrows(HistoryIntegrity.class,app::read);
        assertThrows(HistoryIntegrity.class,()->app.history(null,null,20));
        assertThrows(HistoryIntegrity.class,()->app.submit(mark(2,150)));
    }
}
