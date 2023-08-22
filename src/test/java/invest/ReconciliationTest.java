package invest;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ReconciliationTest {
    private final Book book = new Book();

    void event(String side, int quantity, long cents) {
        book.apply(new Event(book.getVersion(),"2024-01-01",side,"SUN",quantity,cents,10000,0));
    }

    @Test void nonDivisibleSplitCannotMoveNavOrBasis() {
        event("BUY",3,101);
        event("BUY",2,101);
        event("SPLIT",3,0);
        event("SPLIT",2,0);
        var state = book.state();
        assertEquals(1_000_000L,state.get("nav"));
        assertEquals(505L,state.get("basis"));
        assertEquals(505L,state.get("invested"));
        assertEquals(0L,state.get("totalPnl"));
        var exposure = (Map<?,?>)((List<?>)state.get("exposures")).getFirst();
        assertEquals(101L,exposure.get("markNumerator"));
        assertEquals(6,exposure.get("markDenominator"));
        assertEquals(30L,exposure.get("shares"));
        event("SELL",1,20);
        assertEquals(3L,book.state().get("realized"));
        assertEquals(488L,book.state().get("basis"));
        event("SELL",29,20);
        assertEquals(95L,book.state().get("realized"));
        assertEquals(0L,book.state().get("unrealized"));
        assertEquals(1_000_095L,book.state().get("nav"));
    }

    @Test void subCentMarksPreserveValueAndOverflowIsAtomic() {
        event("BUY",1,1);
        event("BUY",999999,1);
        for(int i=0;i<3;i++)event("SPLIT",10,0);
        var prior = book.state();
        assertEquals(1_000_000L,prior.get("invested"));
        assertThrows(ArithmeticException.class,()->event("SPLIT",10,0));
        assertEquals(prior,book.state());
        assertEquals(1000,book.getLots().getFirst().getShares());
    }

    @Test void externalFlowsDoNotAppearAsGainsAndSnapshotsAreIndependent() {
        event("BUY",10,1000);
        var before=book.state();
        var copy=book.snapshot();
        copy.apply(new Event(1,"2024-03-01","SELL","SUN",5,1100,10000,0));
        copy.apply(new Event(2,"2024-04-01","DEPOSIT","SUN",0,300000,10000,0));
        copy.apply(new Event(3,"2024-04-02","DIVIDEND","SUN",0,3,10000,0));
        copy.apply(new Event(4,"2024-06-01","BUY","OAK",1,1000,12000,0));
        assertEquals(before,book.state());
        var end=copy.state();
        assertEquals(1_300_000L,end.get("contributed"));
        assertEquals(300_000L,end.get("deposits"));
        assertEquals(1_301_015L,end.get("nav"));
        assertEquals(500L,end.get("realized"));
        assertEquals(500L,end.get("unrealized"));
        assertEquals(1015L,end.get("totalPnl"));
        assertEquals(6200L,end.get("basis"));
        assertEquals(2,((List<?>)end.get("exposures")).size());
        assertEquals(end,copy.snapshot().state());
    }

    @Test void generatedPartialDisposalsConserveAllBasis() {
        Random rng = new Random(25);
        for (int i=0; i<80; i++) {
            int n=1+rng.nextInt(100);
            int unit=1+rng.nextInt(100);
            int split=2+rng.nextInt(9);
            event("BUY",n,unit);
            event("SPLIT",split,0);
            int remaining=n*split;
            while(remaining>0){
                int take=1+rng.nextInt(remaining);
                event("SELL",take,1+rng.nextInt(50));
                remaining-=take;
                var state=book.state();
                var audit=(Map<?,?>)state.get("audit");
                assertEquals((long)audit.get("purchases"),
                        (long)audit.get("disposedBasis")+(long)state.get("basis"));
                assertEquals((long)state.get("nav")-1_000_000,
                        (long)state.get("realized")+(long)state.get("unrealized"));
            }
            assertEquals(0L,book.state().get("basis"));
        }
    }
}
