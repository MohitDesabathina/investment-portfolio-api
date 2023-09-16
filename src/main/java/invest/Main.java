package invest;

import com.zaxxer.hikari.*;
import java.nio.file.*;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.http.*;
import org.springframework.scheduling.annotation.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;

@SpringBootApplication

public class Main {
    public static void main(String[] args) throws Exception { var context=SpringApplication.run(Main.class,args);
        if(Boolean.getBoolean("invest.probe")){
            try(context){
                var web=(org.springframework.boot.web.server.context.WebServerApplicationContext)context;
                Path signal=Path.of(".runtime","probe-"+testId()+"-"+ProcessHandle.current().pid());
                Files.writeString(signal,Integer.toString(web.getWebServer().getPort()),StandardOpenOption.CREATE_NEW);
                for(int i=0;i<1200 && !Files.exists(Path.of(signal+".stop"));i++) Thread.sleep(100);
            }
        } }

    static String testId(){
        var id=System.getProperty("invest.testId","");
        if(!id.matches("[0-9a-f]{32}")) throw new IllegalArgumentException();
        return id;
    }
    @Bean(destroyMethod="close") Database database() throws Exception {return new Database();}
    @Bean(destroyMethod="close") HikariDataSource dataSource(Database database) {
        var config=new HikariConfig();
        config.setDataSource(database.source);
        config.setMaximumPoolSize(8);
        config.setConnectionTimeout(3000);
        return new HikariDataSource(config);
    }
    @Bean Portfolio portfolio(DataSource ds){return new Portfolio(ds);}
}
@RestController
@RequestMapping("/api")
class Controller {
    final Portfolio app;
    Controller(Portfolio app){this.app=app;}
    record Input(long version,String day,String side,String ticker,int shares,long cents,int fx,long lot){}
    @GetMapping("/state")
    Object state(@RequestParam(value="version",required=false) Long version) {
        return app.read(version).state();
    }
    @GetMapping("/events")
    Object history(@RequestParam(value="version",required=false) Long version,
                   @RequestParam(value="before",required=false) Long before,
                   @RequestParam(value="limit",defaultValue="20") int limit) {
        return app.history(version,before,limit);
    }
    @ExceptionHandler(HistoryIntegrity.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    Map<String,String> damaged(){return Map.of("error","History integrity check failed. Inspect the archive.");}
    @PostMapping(value="/events",headers="X-Lab=local")
    Object trade(@RequestBody Input e){
        if(e.day==null||e.side==null||e.ticker==null)throw new IllegalArgumentException();
        return app.submit(new Event(e.version,e.day,e.side,e.ticker,e.shares,e.cents,e.fx,e.lot));
    }
    @ExceptionHandler({IllegalArgumentException.class,java.time.DateTimeException.class,ArithmeticException.class})
    @ResponseStatus(HttpStatus.BAD_REQUEST) void invalid(){}
    @ExceptionHandler(ConcurrentModificationException.class)
    @ResponseStatus(HttpStatus.CONFLICT) void conflict(){}
}
