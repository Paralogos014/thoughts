package com.mcspacesim.thoughts;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CalculatorTest {
    @Test void fixedUnitsAcceptSuffixesAndSeparateWholeBoxesStacksAndLooseItems() {
        assertEquals("1859", Calculator.evaluate("1cb + 2组 + 3"));
        assertEquals("2592", Calculator.evaluate("（１＋０.５）ＣＢ"));
        assertEquals("27", Calculator.evaluate("1cb / 1组"));
        for (int n : new int[]{0, 1, 63, 64, 65, 1727, 1728, 1729, 1793, 3456}) {
            var q = Calculator.arithmetic(Integer.toString(n)).quantities().getFirst();
            assertEquals(n/1728 + "cb＋" + (n%1728)/64 + "组＋" + n%64 + "件", q.packed());
            assertEquals(q.items(), Calculator.evaluate(q.packed().replace("件", "")));
        }
        var full = Calculator.arithmetic("1728").quantities().getFirst();
        assertEquals("27组", full.stacks());
        assertEquals("1cb", full.boxes());
        assertEquals("约0.037037cb", Calculator.arithmetic("64").quantities().getFirst().boxes());
        assertEquals("", Calculator.arithmetic("-65").quantities().getFirst().packed());
        assertEquals("", Calculator.arithmetic("1/3").quantities().getFirst().packed());
        assertThrows(IllegalArgumentException.class, () -> Calculator.evaluate("2cb组"));
    }

    @Test void unitsApplyOnlyToItemsAndIgnoreCustomStackLimit() {
        var craft = Calculator.craft("1cb", "4", "2", "1组");
        assertEquals("432", craft.value());
        assertEquals("1cb", craft.quantities().getFirst().boxes());
        assertEquals("0.5cb", craft.quantities().get(1).boxes());
        assertEquals("12.5组", craft.quantities().get(2).stacks());
        var collect = Calculator.collect("1组", "0", "16");
        assertEquals("4组＋0件", collect.detail());
        assertEquals("1组", collect.quantities().getFirst().stacks());
        var production = Calculator.production("1组", "20", "3", "3");
        assertEquals("1cb", production.quantities().getFirst().boxes());
        assertEquals("9组", production.quantities().getLast().stacks());
        assertEquals("＜0.000001cb", Calculator.arithmetic("1/100000").quantities().getFirst().boxes());
        assertEquals("9".repeat(256), Calculator.arithmetic("9".repeat(256)).value());
    }

    @Test void arithmeticAndFunctions() {
        assertEquals("130", Calculator.evaluate("２×６４＋（８÷４）"));
        assertEquals("-5", Calculator.evaluate("-(2 + 3)"));
        assertEquals("-1", Calculator.evaluate("-7 % 3"));
        assertEquals("4", Calculator.evaluate("max(ceil(3.1), floor(4.9), abs(-2))"));
        assertEquals("-2", Calculator.evaluate("min(-2, round(-1.5))"));
        assertEquals("0.3", Calculator.evaluate("0.1+0.2"));
        assertEquals("0.000000000000000000000000000001", Calculator.evaluate("1/1000000000000000000000000000000"));
        assertEquals("0.3333333333333333333333333333333333", Calculator.evaluate("1/3"));
    }
    @Test void wholeNumbersRemainExactBeyondDoublePrecision() {
        assertEquals("9007199254740994", Calculator.evaluate("9007199254740993+1"));
        assertEquals("10000000000000000000000000000000000000001", Calculator.evaluate("10000000000000000000000000000000000000000+1"));
        var craft = Calculator.craft("9007199254740993", "2", "3", "0");
        assertEquals("4503599627370497", craft.value());
        assertEquals("9007199254740992", Calculator.production("1", "60", "1", "9007199254740992.99").value());
    }
    @Test void repeatingFractionsStayExactUntilDisplay() {
        assertEquals("2", Calculator.evaluate("ceil(2/3*3)"));
        assertEquals("1", Calculator.evaluate("floor(1/3*3)"));
        assertEquals("-2", Calculator.evaluate("ceil(-2/3*3)"));
        assertEquals("-1", Calculator.evaluate("floor(-1/3*3)"));
        assertEquals("1", Calculator.evaluate("(1/7+2/7)*7/3"));
        assertEquals("0", Calculator.evaluate("(2/3*3)%2"));
        assertEquals("90", Calculator.production("1", "2/3", "1", "1").value());
        assertEquals("3", Calculator.craft("1", "1/3", "1", "0").value());
        assertEquals("1", Calculator.collect("1/3*3", "0", "64").value());
        assertEquals("0", Calculator.production("1", "60", "1/3*3", "2/3").value());
        assertEquals("0.3333333333333333333333333333333333", Calculator.evaluate("1/3"));
        String large = "9".repeat(130);
        assertThrows(IllegalArgumentException.class, () -> Calculator.evaluate(large + "*" + large));
        assertThrows(IllegalArgumentException.class, () -> Calculator.evaluate("1/" + large + "/" + large));
    }
    @Test void planningUsesCeilAndCompleteCycles() {
        var craft = Calculator.craft("2*64+1", "4", "3", "90");
        assertEquals("33", craft.value());
        assertEquals("制作33批，产出132", craft.main());
        assertEquals("需料99，缺9", craft.detail());
        var collection = Calculator.collect("130", "1", "64");
        assertEquals("129", collection.value());
        assertEquals("2组＋1件", collection.detail());
        assertEquals("0", Calculator.collect("2", "10", "64").value());
        var production = Calculator.production("3", "7", "2", "1");
        assertEquals("48", production.value());
        assertTrue(production.detail().startsWith("每机8轮"));
        assertEquals("0", Calculator.production("3", "61", "2", "1").value());
        assertEquals("3", Calculator.craft("0.3", "0.1", "0.2", "0").value());
        assertEquals("6", Calculator.production("1", "0.1", "1", "0.01").value());
    }
    @Test void summariesKeepExactCountsAndLabelRoundedRate() {
        assertEquals("还缺123456789件",Calculator.collect("123456789", "0", "64").main());
        assertEquals("每机8轮，每分约51.4286",Calculator.production("3","7","2","1").detail());
        assertEquals("0组＋0件",Calculator.collect("10","10","16").detail());
        assertEquals("每机0轮，每分＜0.0001",Calculator.production("1","6000000","1","1").detail());
    }

    @Test void rejectsUnsafeAndMalformedInput() {
        for (String input : new String[]{"", "1/0", "1%0", "2(3)", "1..2", "foo(2)", "ceil(1,2)", "min(1)", "1e10", "1+", "(".repeat(50)+"1"+")".repeat(50), "9".repeat(257), "1/"+"1"+"0".repeat(256), "1+".repeat(260)+"1"}) {
            assertThrows(IllegalArgumentException.class, () -> Calculator.evaluate(input), input);
        }
        assertThrows(IllegalArgumentException.class, () -> Calculator.craft("1", "0", "2", "0"));
        assertThrows(IllegalArgumentException.class, () -> Calculator.collect("1", "-1", "64"));
        assertThrows(IllegalArgumentException.class, () -> Calculator.production("1", "0", "1", "1"));
        assertThrows(IllegalArgumentException.class, () -> Calculator.production("1", "1", "1.5", "1"));
        assertThrows(IllegalArgumentException.class, () -> Calculator.production("1"+"0".repeat(200), "1", "1"+"0".repeat(100), "1"));
    }
}
