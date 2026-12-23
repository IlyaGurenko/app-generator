package ru.itone.illya4gurenko.service.generator;

import net.datafaker.Faker;
import net.datafaker.providers.base.Finance;
import ru.itone.illya4gurenko.config.Base;
import ru.itone.illya4gurenko.struct_file.BankClient;
import ru.itone.illya4gurenko.struct_file.FocStatus;
import ru.itone.illya4gurenko.struct_file.GruVistaTab;
import ru.itone.illya4gurenko.struct_file.ProcType;
import ru.itone.illya4gurenko.struct_file.Type;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.UUID;

/**
 * Сервис генерации реалистичных тестовых данных клиентов и записей БД на базе библиотеки {@link Faker}.
 */
public class DataFakerGeneratorService extends Base implements DataGenerator {

    private static final DataFakerGeneratorService INSTANCE = new DataFakerGeneratorService();

    private final Faker faker;

    /**
     * Инициализирует генератор Faker с локалью из конфигурации приложения.
     */
    public DataFakerGeneratorService() {
        String locale = config.getFakerLocale();
        info("Initialized DataFakerGeneratorService with locale={}", locale);
        this.faker = new Faker(new Locale(locale));
    }

    /**
     * Возвращает единственный экземпляр сервиса генерации тестовых данных.
     */
    public static DataFakerGeneratorService getInstance() {
        return INSTANCE;
    }

    /**
     * Генерирует случайную клиентскую запись и форматирует её в строку фиксированной ширины.
     */
    @Override
    public String generateData() {
        try {
            BankClient bankClient = new BankClient(
                    faker.name().fullName(),
                    faker.finance().creditCard(Finance.CreditCardType.AMERICAN_EXPRESS).replace("-", ""),
                    faker.options().option(Type.class),
                    String.valueOf(faker.number().numberBetween(1, 1000001))
            );
            return bankClient.toString();
        } catch (Exception e) {
            error("Failed to generate mock client row", e);
            throw new RuntimeException("Data generation error", e);
        }
    }

    /**
     * Генерирует случайную запись для прямой вставки в таблицу Oracle {@code GRU.GRU_VISTA_TAB}.
     */
    @Override
    public GruVistaTab generateGruVistaRecord() {
        try {
            LocalDateTime now = LocalDateTime.now();

            return new GruVistaTab(
                    faker.number().randomNumber(10, true),
                    faker.finance().creditCard().replace("-", ""),
                    "RUB",
                    BigDecimal.valueOf(faker.number().randomDouble(3, 10, 100000)),
                    faker.options().option(Type.class),
                    now,
                    faker.number().randomNumber(8, true),
                    faker.number().randomNumber(12, true),
                    BigDecimal.valueOf(faker.number().randomDouble(3, 1000, 50000)),
                    BigDecimal.valueOf(faker.number().randomDouble(3, 50000, 100000)),
                    "Mock transaction " + faker.regexify("[A-Z0-9]{10}"),
                    faker.number().randomNumber(5, true),
                    FocStatus.WAIT,
                    now,
                    ProcType.IMMEDIATE,
                    UUID.randomUUID().toString()
            );
        } catch (Exception e) {
            error("Failed to generate mock GruVistaTab record", e);
            throw new RuntimeException("Data generation error", e);
        }
    }
}
