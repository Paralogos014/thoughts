package com.mcspacesim.thoughts;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/** Local scratch calculations only; results never authorize inventory or machine actions. */
public final class Calculator {
    private static final MathContext REPEATING = new MathContext(34, RoundingMode.HALF_UP);
    private static final Fraction SIXTY = Fraction.of(BigDecimal.valueOf(60));
    private static final int STACK = 64, BOX = STACK * 27;
    private Calculator() {}

    public record Result(String main, String detail, String value, List<Quantity> quantities) {}
    public record Quantity(String label, String items, String stacks, String boxes, String packed) {
        public String summary() { return stacks + "  ·  " + boxes; }
        public String line() {
            return label + " " + items + "件  " + summary() + (packed.isEmpty() ? "" : "  (" + packed + ")");
        }
    }

    // Convert the original fraction before rounding, including theoretical rates. A display
    // conversion must not exceed the parser's limits or change the value copied back into it.
    private static String scaled(Fraction value, int size, String unit) {
        BigDecimal n = new BigDecimal(value.numerator);
        BigDecimal d = new BigDecimal(value.denominator.multiply(BigInteger.valueOf(size)));
        BigDecimal q = n.divide(d, 6, RoundingMode.HALF_UP).stripTrailingZeros();
        if (q.signum() == 0 && n.signum() != 0) return (n.signum() < 0 ? "＞-0.000001" : "＜0.000001") + unit;
        return (q.multiply(d).compareTo(n) == 0 ? "" : "约") + q.toPlainString() + unit;
    }
    private static Quantity quantity(String label, Fraction value) {
        String packed = "";
        if (value.signum() >= 0 && value.denominator.equals(BigInteger.ONE)) {
            var split = value.numerator.divideAndRemainder(BigInteger.valueOf(BOX));
            int rest = split[1].intValueExact();
            packed = split[0] + "cb＋" + rest / STACK + "组＋" + rest % STACK + "件";
        }
        return new Quantity(label, plain(value), scaled(value, STACK, "组"), scaled(value, BOX, "cb"), packed);
    }

    public static Result arithmetic(String expression) {
        Fraction amount = parse(expression);
        String value = plain(amount);
        return new Result("= " + value, "", value, List.of(quantity("结果", amount)));
    }

    public static String evaluate(String expression) { return plain(parse(expression)); }

    public static Result craft(String desired, String perBatch, String materialPerBatch, String ownedMaterial) {
        Fraction target = nonnegative(desired), output = positive(perBatch);
        Fraction material = nonnegative(materialPerBatch), owned = nonnegative(ownedMaterial);
        Fraction batches = target.divide(output, 0, RoundingMode.CEILING);
        Fraction total = batches.multiply(output), needed = batches.multiply(material);
        Fraction deficit = needed.subtract(owned).max(Fraction.ZERO);
        return new Result("制作" + plain(batches) + "批，产出" + plain(total),
                "需料" + plain(needed) + "，缺" + plain(deficit), plain(batches),
                List.of(quantity("产出", total), quantity("需料", needed), quantity("缺料", deficit)));
    }

    public static Result collect(String desired, String have, String stackSize) {
        Fraction target = nonnegative(desired), owned = nonnegative(have), stack = positive(stackSize);
        Fraction missing = target.subtract(owned).max(Fraction.ZERO);
        Fraction full = missing.divideToIntegralValue(stack), remainder = missing.remainder(stack);
        return new Result("还缺" + plain(missing) + "件",
                plain(full) + "组＋" + plain(remainder) + "件", plain(missing), List.of(quantity("还缺", missing)));
    }

    public static Result production(String perCycle, String seconds, String machines, String minutes) {
        Fraction output = nonnegative(perCycle), duration = positive(seconds);
        Fraction count = nonnegative(machines), time = nonnegative(minutes);
        if (!count.denominator.equals(BigInteger.ONE)) throw error("机器数须为整数");
        Fraction cycles = time.multiply(SIXTY).divide(duration, 0, RoundingMode.FLOOR);
        Fraction total = cycles.multiply(count).multiply(output);
        Fraction rate = output.multiply(count).multiply(SIXTY).divide(duration);
        return new Result("共可产出" + plain(total),
                "每机" + plain(cycles) + "轮，每分" + displayRate(rate), plain(total),
                List.of(quantity("总产量", total), quantity("每分钟", rate)));
    }

    private static Fraction nonnegative(String input) {
        Fraction value = parse(input);
        if (value.signum() < 0) throw error("数值不能为负");
        return value;
    }
    private static Fraction positive(String input) {
        Fraction value = nonnegative(input);
        if (value.signum() == 0) throw error("数值必须大于零");
        return value;
    }
    private static Fraction parse(String input) {
        if (input == null || input.isBlank()) throw error("请输入算式");
        if (input.length() > 512) throw error("算式过长");
        try {
            Parser parser = new Parser(input);
            Fraction value = parser.expression();
            parser.space();
            if (parser.position != parser.input.length()) throw error("算式格式有误");
            return value;
        } catch (ArithmeticException ex) { throw error("数值超出范围"); }
    }
    private static String plain(Fraction value) { return value.decimal().stripTrailingZeros().toPlainString(); }
    private static String displayRate(Fraction value) {
        BigDecimal rate = value.decimal();
        // Keep inventory and whole-cycle counts exact. Mark estimates only for the theoretical rate.
        if(rate.scale()<=4)return rate.stripTrailingZeros().toPlainString();
        BigDecimal rounded=rate.setScale(4,RoundingMode.HALF_UP);
        return rounded.signum()==0?"＜0.0001":"约"+rounded.stripTrailingZeros().toPlainString();
    }
    private static IllegalArgumentException error(String text) { return new IllegalArgumentException(text); }

    /** Reduced fractions keep rounding out of batch/cycle decisions. Bounds apply after every operation. */
    private record Fraction(BigInteger numerator, BigInteger denominator) {
        static final Fraction ZERO = new Fraction(BigInteger.ZERO, BigInteger.ONE);
        Fraction {
            if (denominator.signum() == 0) throw error("不能除以零");
            if (denominator.signum() < 0) { numerator = numerator.negate(); denominator = denominator.negate(); }
            BigInteger gcd = numerator.gcd(denominator);
            numerator = numerator.divide(gcd);
            denominator = denominator.divide(gcd);
            if (numerator.abs().toString().length() > 256 || denominator.toString().length() > 257)
                throw error("数值超出范围");
        }
        static Fraction of(BigDecimal value) {
            value = value.stripTrailingZeros();
            if (value.precision() > 256 || value.scale() > 256 || (long)value.precision() - value.scale() > 256)
                throw error("数值超出范围");
            return value.scale() < 0
                    ? new Fraction(value.unscaledValue().multiply(BigInteger.TEN.pow(-value.scale())), BigInteger.ONE)
                    : new Fraction(value.unscaledValue(), BigInteger.TEN.pow(value.scale()));
        }
        Fraction add(Fraction b) { return new Fraction(numerator.multiply(b.denominator).add(b.numerator.multiply(denominator)), denominator.multiply(b.denominator)); }
        Fraction subtract(Fraction b) { return add(b.negate()); }
        Fraction multiply(Fraction b) { return new Fraction(numerator.multiply(b.numerator), denominator.multiply(b.denominator)); }
        Fraction divide(Fraction b) { return new Fraction(numerator.multiply(b.denominator), denominator.multiply(b.numerator)); }
        Fraction divide(Fraction b, int scale, RoundingMode mode) { return divide(b).setScale(scale, mode); }
        Fraction divideToIntegralValue(Fraction b) { return divide(b).setScale(0, RoundingMode.DOWN); }
        Fraction remainder(Fraction b) { return subtract(divideToIntegralValue(b).multiply(b)); }
        Fraction negate() { return new Fraction(numerator.negate(), denominator); }
        Fraction abs() { return signum() < 0 ? negate() : this; }
        int signum() { return numerator.signum(); }
        int compare(Fraction b) { return numerator.multiply(b.denominator).compareTo(b.numerator.multiply(denominator)); }
        Fraction min(Fraction b) { return compare(b) <= 0 ? this : b; }
        Fraction max(Fraction b) { return compare(b) >= 0 ? this : b; }
        Fraction setScale(int scale, RoundingMode mode) {
            return of(new BigDecimal(numerator).divide(new BigDecimal(denominator), scale, mode));
        }
        BigDecimal decimal() {
            BigDecimal n = new BigDecimal(numerator), d = new BigDecimal(denominator);
            BigDecimal value;
            try { value = n.divide(d); }
            catch (ArithmeticException ex) { value = n.divide(d, REPEATING); }
            value = value.stripTrailingZeros();
            if (value.precision() > 256 || value.scale() > 256 || (long)value.precision() - value.scale() > 256)
                throw error("数值超出范围");
            return value;
        }
    }

    private static final class Parser {
        final String input;
        int position, depth;
        Parser(String input) {
            StringBuilder normalized = new StringBuilder();
            for (char c : input.toCharArray()) {
                if (c >= '\uFF01' && c <= '\uFF5E') c -= 0xFEE0;
                normalized.append(c == '×' ? '*' : c == '÷' ? '/' : c == '−' ? '-' : c);
            }
            this.input = normalized.toString();
        }
        void space() { while (position < input.length() && Character.isWhitespace(input.charAt(position))) position++; }
        boolean take(char c) { space(); if (position < input.length() && input.charAt(position) == c) { position++; return true; } return false; }
        Fraction expression() {
            Fraction value = term();
            while (true) {
                if (take('+')) value = value.add(term());
                else if (take('-')) value = value.subtract(term());
                else return value;
            }
        }
        Fraction term() {
            Fraction value = measured();
            while (true) {
                if (take('*')) value = value.multiply(measured());
                else if (take('/')) value = value.divide(measured());
                else if (take('%')) {
                    Fraction divisor = measured();
                    if (divisor.signum() == 0) throw error("不能除以零");
                    value = value.remainder(divisor);
                } else return value;
            }
        }
        Fraction measured() {
            Fraction value = atom();
            if (take('组')) return value.multiply(Fraction.of(BigDecimal.valueOf(STACK)));
            if (input.regionMatches(true, position, "cb", 0, 2)) {
                position += 2;
                return value.multiply(Fraction.of(BigDecimal.valueOf(BOX)));
            }
            return value;
        }
        Fraction atom() {
            if (++depth > 48) throw error("算式嵌套过深");
            try {
                if (take('+')) return atom();
                if (take('-')) return atom().negate();
                if (take('(')) {
                    Fraction value = expression();
                    if (!take(')')) throw error("缺少右括号");
                    return value;
                }
                space();
                int start = position;
                while (position < input.length() && Character.isLetter(input.charAt(position))) position++;
                if (position > start) return function(input.substring(start, position));
                while (position < input.length() && ((input.charAt(position) >= '0' && input.charAt(position) <= '9') || input.charAt(position) == '.')) position++;
                if (position == start) throw error("算式格式有误");
                try { return Fraction.of(new BigDecimal(input.substring(start, position))); }
                catch (NumberFormatException ex) { throw error("数字格式有误"); }
            } finally { depth--; }
        }
        Fraction function(String name) {
            if (!take('(')) throw error("函数缺少括号");
            List<Fraction> values = new ArrayList<>();
            values.add(expression());
            while (take(',')) values.add(expression());
            if (!take(')')) throw error("缺少右括号");
            if ((name.equals("min") || name.equals("max")) && values.size() >= 2) {
                Fraction result = values.getFirst();
                for (Fraction value : values) result = name.equals("min") ? result.min(value) : result.max(value);
                return result;
            }
            if (values.size() != 1) throw error("函数参数有误");
            Fraction value = values.getFirst();
            return switch (name) {
                case "ceil" -> value.setScale(0, RoundingMode.CEILING);
                case "floor" -> value.setScale(0, RoundingMode.FLOOR);
                case "round" -> value.setScale(0, RoundingMode.HALF_UP);
                case "abs" -> value.abs();
                default -> throw error("未知函数");
            };
        }
    }
}
