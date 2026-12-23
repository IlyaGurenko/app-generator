package ru.itone.illya4gurenko.struct_file;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Модель записи таблицы Oracle {@code GRU.GRU_VISTA_TAB} для прямой генерации тестовых данных в БД.
 */
public class GruVistaTab {

    private Long id;
    private String systemAccount;
    private String currency;
    private BigDecimal xalfa;
    private Type operation;
    private LocalDateTime timeStamp;
    private Long pomId;
    private Long uterrario;
    private BigDecimal oldTBal;
    private BigDecimal newTBal;
    private String addInfo;
    private Long fileId;
    private FocStatus focStatus;
    private LocalDateTime focTS;
    private ProcType focType;

    /**
     * Создаёт экземпляр записи {@code GRU_VISTA_TAB} с полным набором транзакционных и служебных полей.
     */
    public GruVistaTab(Long id,
                       String systemAccount,
                       String currency,
                       BigDecimal xalfa,
                       Type operation,
                       LocalDateTime timeStamp,
                       Long pomId,
                       Long uterrario,
                       BigDecimal oldTBal,
                       BigDecimal newTBal,
                       String addInfo,
                       Long fileId,
                       FocStatus focStatus,
                       LocalDateTime focTS,
                       ProcType focType,
                       String svfeLoadId) {
        this.id = id;
        this.systemAccount = systemAccount;
        this.currency = currency;
        this.xalfa = xalfa;
        this.operation = operation;
        this.timeStamp = timeStamp;
        this.pomId = pomId;
        this.uterrario = uterrario;
        this.oldTBal = oldTBal;
        this.newTBal = newTBal;
        this.addInfo = addInfo;
        this.fileId = fileId;
        this.focStatus = focStatus;
        this.focTS = focTS;
        this.focType = focType;
    }

    /**
     * Возвращает идентификатор записи.
     */
    public Long getId() {
        return id;
    }

    /**
     * Возвращает системный номер счёта клиента.
     */
    public String getSystemAccount() {
        return systemAccount;
    }

    /**
     * Возвращает буквенный код валюты операции.
     */
    public String getCurrency() {
        return currency;
    }

    /**
     * Возвращает сумму операции.
     */
    public BigDecimal getXalfa() {
        return xalfa;
    }

    /**
     * Возвращает тип банковской операции.
     */
    public Type getOperation() {
        return operation;
    }

    /**
     * Возвращает дату и время операции.
     */
    public LocalDateTime getTimeStamp() {
        return timeStamp;
    }

    /**
     * Возвращает идентификатор POM.
     */
    public Long getPomId() {
        return pomId;
    }

    /**
     * Возвращает идентификатор uterrario.
     */
    public Long getUterrario() {
        return uterrario;
    }

    /**
     * Возвращает баланс счёта до выполнения операции.
     */
    public BigDecimal getOldTBal() {
        return oldTBal;
    }

    /**
     * Возвращает баланс счёта после выполнения операции.
     */
    public BigDecimal getNewTBal() {
        return newTBal;
    }

    /**
     * Возвращает дополнительное текстовое описание транзакции.
     */
    public String getAddInfo() {
        return addInfo;
    }

    /**
     * Возвращает идентификатор исходного файла.
     */
    public Long getFileId() {
        return fileId;
    }

    /**
     * Возвращает статус обработки записи.
     */
    public FocStatus getFocStatus() {
        return focStatus;
    }

    /**
     * Возвращает временную метку статуса обработки.
     */
    public LocalDateTime getFocTS() {
        return focTS;
    }

    /**
     * Возвращает тип обработки записи.
     */
    public ProcType getFocType() {
        return focType;
    }
}
