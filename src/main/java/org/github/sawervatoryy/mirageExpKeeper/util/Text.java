package org.github.sawervatoryy.mirageExpKeeper.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.Map;

/** Цвета (&f, &#00ACFF), подстановка {переменных} и форматирование чисел. */
public final class Text {

    private static final LegacyComponentSerializer SERIALIZER = LegacyComponentSerializer.builder()
            .character('&')
            .hexColors()
            .build();

    private Text() {
    }

    public static String apply(String template, Map<String, String> values) {
        String result = template;
        for (Map.Entry<String, String> entry : values.entrySet()) {
            result = result.replace('{' + entry.getKey() + '}', entry.getValue());
        }
        return result;
    }

    public static Component color(String text) {
        return SERIALIZER.deserialize(text);
    }

    /** Компонент для названия/лора предмета — без курсива. */
    public static Component item(String text) {
        return color(text).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public static String number(long value) {
        DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(Locale.ROOT);
        symbols.setGroupingSeparator(' ');
        return new DecimalFormat("#,###", symbols).format(value);
    }

    public static String roman(int number) {
        String[] small = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
        return number >= 1 && number <= small.length ? small[number - 1] : Integer.toString(number);
    }
}
