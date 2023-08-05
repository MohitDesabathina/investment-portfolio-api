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

    

    
}
