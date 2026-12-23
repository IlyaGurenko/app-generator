package ru.itone.illya4gurenko.struct_file;

import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Генератор имени банковского реестра по фиксированному шаблону вида {@code Z001002.GPB_ENROLL1.298}.
 */
public class TitleFile {

    private static final char FIRST_CHAR = 'Z';
    private static final char POINT = '.';
    private static final char LINE = '_';
    private static final String ENROLL = "ENROLL";
    private static final AtomicInteger NUMBER_COUNTER = new AtomicInteger(0);

    private final int codeBank;
    private final int codeFilial;
    private final String nameAES;
    private final int julianDate;
    private final int number;

    /**
     * Инициализирует реквизиты имени файла, вычисляет текущий день года и инкрементирует порядковый номер.
     */
    public TitleFile(int codeBank, int codeFilial, String nameAES) {
        LocalDate date = LocalDate.now();
        this.julianDate = date.getDayOfYear();
        this.codeBank = codeBank;
        this.codeFilial = codeFilial;
        this.nameAES = nameAES;
        this.number = NUMBER_COUNTER.incrementAndGet();
    }

    /**
     * Формирует итоговую строку имени файла по шаблону реестра.
     */
    @Override
    public String toString() {
        return String.format("%1s%03d%03d%1s%s%1s%s%d%1s%03d",
                FIRST_CHAR, codeBank, codeFilial, POINT, nameAES, LINE, ENROLL, number, POINT, julianDate);
    }
}
