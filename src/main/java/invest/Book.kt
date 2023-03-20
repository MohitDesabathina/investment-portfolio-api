package invest

import java.time.LocalDate
import java.time.temporal.ChronoUnit.DAYS
import java.math.BigDecimal
import java.math.RoundingMode.HALF_UP
import kotlin.math.pow

enum class Side { BUY, SELL, SPLIT, DIVIDEND, MARK, DEPOSIT }
data class Event(val version:Long, val day:String, val side:String, val ticker:String,
                 val shares:Int, val cents:Long, val fx:Int, val lot:Long)
data class Lot(val id:Long, val ticker:String, var shares:Int, var basis:Long)

private fun ratio(value:Long, n:Int, d:Int):Long = BigDecimal.valueOf(value)
    .multiply(BigDecimal.valueOf(n.toLong())).divide(BigDecimal.valueOf(d.toLong()),0,HALF_UP).longValueExact()

// A trade or mark resets the denominator. Until then each lot has undergone the same
// splits as the mark, so the lot's aggregate valuation is always an exact number of cents.
private data class Quote(val cents:Long, val denominator:Int=1) {
    fun split(factor:Int) = Quote(cents, Math.multiplyExact(denominator,factor))
    fun display() = ratio(cents,1,denominator)
    fun value(shares:Int):Long {
        check(shares > 0 && shares % denominator == 0)
        return Math.multiplyExact(cents, (shares / denominator).toLong())
    }
}

class Book {
    val lots=mutableListOf<Lot>()
    private val marks=mutableMapOf<String,Quote>()
    private var cash=1_000_000L
    private var realized=0L
    private var dividends=0L
    private var purchases=0L
    private var disposals=0L
    private var disposedBasis=0L
    private var contributed=cash
    private val origin=LocalDate.of(2024,1,1)
    private var day=origin
    private var anchor=cash
    private var linked=1.0
    private val deposits=mutableListOf(origin to cash)
    var version=0L
        private set

    fun snapshot(): Book = Book().also { copy ->
        copy.lots.addAll(lots.map { it.copy() })
        copy.marks.putAll(marks)
        copy.cash=cash
        copy.realized=realized
        copy.dividends=dividends
        copy.purchases=purchases
        copy.disposals=disposals
        copy.disposedBasis=disposedBasis
        copy.contributed=contributed
        copy.day=day
        copy.anchor=anchor
        copy.linked=linked
        copy.deposits.clear()
        copy.deposits.addAll(deposits)
        copy.version=version
    }

    private fun value():Long=lots.fold(cash) { total,l ->
        Math.addExact(total,marks.getValue(l.ticker).value(l.shares))
    }

    fun apply(e:Event) {
        require(e.version==version)
        val date=LocalDate.parse(e.day)
        require(date>=day && date.year<=2100)
        val op=Side.valueOf(e.side)
        require(e.ticker=="SUN" && e.fx==10000 || e.ticker=="OAK" && e.fx in 1000..50000)
        require(e.shares in 0..1_000_000 && e.cents in 0L..100_000_000L && e.lot>=0)
        require(op==Side.SELL || e.lot==0L)
        require(op==Side.BUY || op==Side.SELL || op==Side.SPLIT || e.shares==0)
        val price=ratio(e.cents,e.fx,10000)
        require(op==Side.SPLIT || price>0)
        val nextVersion=Math.incrementExact(version)
        val held=lots.filter { it.ticker==e.ticker }
        val units=held.sumOf { it.shares.toLong() }
        val nav=value()
        val current=held.fold(0L) { sum,l -> Math.addExact(sum,marks.getValue(l.ticker).value(l.shares)) }
        // Price-changing events revalue the entire holding. Validate before touching any lot.
        fun checkMark() {
            Math.addExact(nav-current, Math.multiplyExact(price,units))
        }
        when(op) {
            Side.BUY -> {
                val cost=Math.multiplyExact(price,e.shares.toLong())
                require(e.shares>0 && cost<=cash)
                checkMark()
                purchases=Math.addExact(purchases,cost)
                marks[e.ticker]=Quote(price)
                lots.add(Lot(nextVersion,e.ticker,e.shares,cost))
                cash-=cost
            }
            Side.SELL -> {
                require(e.shares>0)
                checkMark()
                var left=e.shares
                var basis=0L
                val updates=mutableListOf<Pair<Lot,Long>>()
                for(lot in held) {
                    if(e.lot!=0L && lot.id!=e.lot) continue
                    val sold=minOf(lot.shares,left)
                    val portion=ratio(lot.basis,sold,lot.shares)
                    basis=Math.addExact(basis,portion)
                    updates.add(lot to portion)
                    left-=sold
                    if(left==0) break
                }
                require(left==0)
                val proceeds=Math.multiplyExact(price,e.shares.toLong())
                val nextCash=Math.addExact(cash,proceeds)
                val nextDisposals=Math.addExact(disposals,proceeds)
                val nextBasis=Math.addExact(disposedBasis,basis)
                val nextRealized=Math.addExact(realized,proceeds-basis)
                left=e.shares
                for((lot,portion) in updates) {
                    val sold=minOf(left,lot.shares)
                    lot.shares-=sold
                    lot.basis-=portion
                    left-=sold
                }
                lots.removeIf { it.shares==0 }
                realized=nextRealized
                disposals=nextDisposals
                disposedBasis=nextBasis
                cash=nextCash
                marks[e.ticker]=Quote(price)
            }
            Side.SPLIT -> {
                require(held.isNotEmpty() && e.shares in 2..10 && e.cents==0L)
                val adjusted=marks.getValue(e.ticker).split(e.shares)
                val counts=held.map { Math.multiplyExact(it.shares,e.shares) }
                held.forEachIndexed { i,l -> l.shares=counts[i] }
                marks[e.ticker]=adjusted
            }
            Side.DIVIDEND -> {
                require(held.isNotEmpty())
                val amount=Math.multiplyExact(units,price)
                Math.addExact(nav,amount)
                dividends=Math.addExact(dividends,amount)
                cash+=amount
            }
            Side.MARK -> {
                require(held.isNotEmpty())
                checkMark()
                marks[e.ticker]=Quote(price)
            }
            Side.DEPOSIT -> {
                require(e.ticker=="SUN")
                val nextAnchor=Math.addExact(nav,price)
                val nextLinked=linked*(nav.toDouble()/anchor)
                require(nextLinked.isFinite())
                contributed=Math.addExact(contributed,price)
                linked=nextLinked
                cash+=price
                anchor=nextAnchor
                deposits.add(date to price)
            }
        }
        version=nextVersion
        day=date
    }

    private fun irr(end:Long):Double? {
        if(day==origin || end<=0) return null
        fun excess(rate:Double):Double {
            var total=0.0
            for((date,amount) in deposits) {
                total+=amount*(1+rate).pow(DAYS.between(date,day)/365.0)
                if(total>end) return 1.0
            }
            return total-end
        }
        var lo=-0.999999999
        var hi=10000.0
        if(excess(lo)>0 || excess(hi)<0) return null
        repeat(90) {
            val mid=(lo+hi)/2
            if(excess(mid)>0) hi=mid else lo=mid
        }
        return (lo+hi)/2
    }

    fun state():Map<String,Any?> {
        val end=value()
        val invested=end-cash
        val basis=lots.fold(0L) { sum,l -> Math.addExact(sum,l.basis) }
        val unrealized=invested-basis
        val totalPnl=end-contributed
        // Accumulate gross cash streams in arbitrary precision even when net fits Long.
        val expectedCash=contributed.toBigInteger()+dividends.toBigInteger()+
            disposals.toBigInteger()-purchases.toBigInteger()
        val expectedPnl=realized.toBigInteger()+dividends.toBigInteger()+unrealized.toBigInteger()
        val navDifference=(totalPnl.toBigInteger()-expectedPnl).longValueExact()
        val cashDifference=(cash.toBigInteger()-expectedCash).longValueExact()
        val basisDifference=purchases-disposedBasis-basis
        check(navDifference==0L && cashDifference==0L && basisDifference==0L &&
              realized==disposals-disposedBasis)
        val positions=lots.groupBy { it.ticker }.map { (ticker,holding) ->
            val quote=marks.getValue(ticker)
            val amount=holding.sumOf { quote.value(it.shares) }
            val cost=holding.sumOf { it.basis }
            mapOf("ticker" to ticker, "currency" to if(ticker=="SUN") "USD" else "EUR",
                "shares" to holding.sumOf { it.shares.toLong() }, "value" to amount, "basis" to cost,
                "weight" to amount.toDouble()/end, "unrealized" to amount-cost,
                "markNumerator" to quote.cents, "markDenominator" to quote.denominator)
        }
        val details=lots.map { l ->
            val amount=marks.getValue(l.ticker).value(l.shares)
            mapOf("id" to l.id, "ticker" to l.ticker, "shares" to l.shares, "basis" to l.basis,
                  "value" to amount, "unrealized" to amount-l.basis)
        }
        val audit=mapOf("purchases" to purchases, "disposals" to disposals,
            "disposedBasis" to disposedBasis, "navDifference" to navDifference,
            "basisDifference" to basisDifference, "cashDifference" to cashDifference)
        val twr=linked*(end.toDouble()/anchor)-1
        check(twr.isFinite())
        return mapOf("version" to version,"day" to day.toString(),"cash" to cash,"nav" to end,
            "realized" to realized,"dividends" to dividends,"lots" to details,
            "marks" to marks.mapValues { it.value.display() }, "twr" to twr,"mwr" to irr(end),
            "contributed" to contributed,"deposits" to contributed-deposits.first().second,
            "invested" to invested,"basis" to basis,"unrealized" to unrealized,"totalPnl" to totalPnl,
            "reconciled" to true,"audit" to audit,"exposures" to positions)
    }
}

