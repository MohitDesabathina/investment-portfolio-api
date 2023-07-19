package invest;

import java.util.*;
import java.util.concurrent.*;
import java.nio.file.*;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

class PortfolioTest {
    static EmbeddedPostgres pg;
    static com.zaxxer.hikari.HikariDataSource pool;
    static Portfolio app;
    @BeforeAll static void init()throws Exception {
        pg=Database.open(Files.createTempDirectory(Path.of("target"),"test"));
        pool=new com.zaxxer.hikari.HikariDataSource();
        pool.setDataSource(pg.getPostgresDatabase());
        pool.setMaximumPoolSize(8);
        app=new Portfolio(pool);
    }
    @AfterAll static void end()throws Exception{
        if(pool!=null)pool.close();
        if(pg!=null)pg.close();
    }
    long count(String sql){return app.getDb().queryForObject(sql,Long.class);}
    @BeforeEach void clear(){app.getDb().execute("TRUNCATE history;UPDATE head SET version=0");}
    Event trade(long v,String op,int qty,long price,long lot){
        return new Event(v,"2024-01-01",op,"SUN",qty,price,10000,lot);
    }
    @Test void lotSelection(){
        app.submit(trade(0,"BUY",10,1000,0));app.submit(trade(1,"BUY",10,1500,0));
        app.submit(trade(2,"SELL",2,2000,2));app.submit(trade(3,"SELL",3,2000,0));
        var book=app.read();
        assertEquals(4000L,book.state().get("realized"));
        assertEquals(7000L,book.getLots().getFirst().getBasis());
        assertEquals(12000L,book.getLots().getLast().getBasis());
        assertThrows(IllegalArgumentException.class,()->app.submit(trade(4,"SELL",8,1500,1)));
        assertEquals(4,count("SELECT version FROM head"));
    }
    @Test void actions(){
        app.submit(new Event(0,"2024-01-01","BUY","OAK",5,1000,11000,0));
        app.submit(new Event(1,"2024-01-02","SPLIT","OAK",2,0,11000,0));
        assertEquals(5500L,app.read().getLots().getFirst().getBasis());
        app.submit(new Event(2,"2024-01-03","DIVIDEND","OAK",0,10,12000,0));
        assertEquals(1000120L,app.read().state().get("nav"));
        assertThrows(IllegalArgumentException.class,()->app.submit(trade(3,"BUY",3,100,0)));
    }
    @Test void returns(){
        app.submit(trade(0,"BUY",100,10000,0));
        assertNull(app.read().state().get("mwr"));
        var r=app.submit(new Event(1,"2024-12-31","MARK","SUN",0,11000,10000,0));
        assertEquals(0.10,(Double)r.get("mwr"),1e-9);
        app.submit(new Event(2,"2024-12-31","DEPOSIT","SUN",0,100000,10000,0));
        var finalState=app.submit(new Event(3,"2025-12-31","MARK","SUN",0,12200,10000,0));
        assertEquals(0.21,(Double)finalState.get("twr"),1e-9);
        assertEquals(0.10,(Double)finalState.get("mwr"),1e-9);
    }
    @Test void concurrent()throws Exception{
        try(var pool=Executors.newFixedThreadPool(6)){
            var results=new ArrayList<Future<Integer>>();
            for(int i=0;i<12;i++)results.add(pool.submit(()->{
                try{app.submit(trade(0,"BUY",1,100,0));return 1;}
                catch(ConcurrentModificationException stale){return 0;}
            }));
            int ok=0;for(var r:results)ok+=r.get();assertEquals(1,ok);
        }
        assertEquals(1,count("SELECT count(*) FROM history"));
    }
    @Test @org.junit.jupiter.api.condition.EnabledIfSystemProperty(named="full",matches="true")
    void load()throws Exception{
        app.submit(trade(0,"BUY",10,1000,0));
        app.getDb().execute("INSERT INTO history SELECT i,'2024-01-01','MARK','SUN',0,1000+i,10000,0 FROM generate_series(1,2000) i; UPDATE head SET version=2001");
        var rows=new ArrayList<String>();rows.add("elapsed_ns");
        for(int i=0;i<200;i++){
            long t=System.nanoTime();var state=app.read().state();rows.add(Long.toString(System.nanoTime()-t));
            assertEquals(1020000L,state.get("nav"));
        }
        Files.write(Path.of("target","hot.csv"),rows);
    }
}
