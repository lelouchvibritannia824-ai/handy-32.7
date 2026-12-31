package de.taschenhandy;

import java.math.BigDecimal;
import java.math.MathContext;

/** Taschenrechner, rechnet von links nach rechts wie ein einfacher Handrechner. */
public final class Calc {
    public static String shown = "0";
    private static BigDecimal acc;
    private static String op = "";
    private static boolean fresh = true;

    private Calc() {}

    public static String pending() { return acc == null ? "" : format(acc) + " " + op; }

    public static void press(String k) {
        if (k.equals("C") || shown.equals("Error")) {
            shown = "0"; acc = null; op = ""; fresh = true;
            if (k.equals("C")) return;
        }
        switch (k) {
            case "<" -> {
                if (!fresh) shown = shown.length() <= 1 || shown.length() == 2 && shown.startsWith("-") ? "0" : shown.substring(0, shown.length() - 1);
            }
            case "+/-" -> {
                if (!shown.equals("0")) shown = shown.startsWith("-") ? shown.substring(1) : "-" + shown;
            }
            case "%" -> { shown = format(new BigDecimal(shown).movePointLeft(2)); fresh = false; }
            case "+", "-", "×", "÷" -> {
                if (!fresh || acc == null) calculate();
                if (!shown.equals("Error")) { acc = new BigDecimal(shown); op = k; fresh = true; }
            }
            case "=" -> { calculate(); acc = null; op = ""; fresh = true; }
            default -> {
                if (fresh) { shown = "0"; fresh = false; }
                if (k.equals(".")) { if (!shown.contains(".")) shown += "."; }
                else if (shown.length() < 14) shown = shown.equals("0") ? k : shown + k;
            }
        }
    }

    /** Zeichen von der Tastatur. */
    public static void type(char c) {
        if (c >= '0' && c <= '9' || c == '+' || c == '-' || c == '%' || c == '=') press(String.valueOf(c));
        else if (c == '.' || c == ',') press(".");
        else if (c == '*' || c == 'x') press("×");
        else if (c == '/' || c == ':') press("÷");
        else if (c == 'c' || c == 'C') press("C");
    }

    private static void calculate() {
        if (acc == null) return;
        BigDecimal b = new BigDecimal(shown);
        if (op.equals("÷") && b.signum() == 0) { shown = "Error"; acc = null; op = ""; fresh = true; return; }
        BigDecimal r = switch (op) {
            case "+" -> acc.add(b, MathContext.DECIMAL64);
            case "-" -> acc.subtract(b, MathContext.DECIMAL64);
            case "×" -> acc.multiply(b, MathContext.DECIMAL64);
            default -> acc.divide(b, new MathContext(12));
        };
        shown = format(r);
    }

    private static String format(BigDecimal v) {
        if (v.signum() == 0) return "0";
        v = v.round(new MathContext(12)).stripTrailingZeros();
        String s = v.toPlainString();
        return s.length() > 16 ? v.toString() : s;
    }
}
