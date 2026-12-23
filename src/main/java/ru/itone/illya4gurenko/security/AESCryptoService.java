package ru.itone.illya4gurenko.security;

import ru.itone.illya4gurenko.config.Base;

import javax.crypto.BadPaddingException;
import javax.crypto.Cipher;
import javax.crypto.IllegalBlockSizeException;
import javax.crypto.NoSuchPaddingException;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/**
 * Сервис симметричного шифрования и дешифрования строк по алгоритму AES.
 * При отсутствии файла ключа переходит в выключенный режим и возвращает исходные строки без преобразования.
 */
public class AESCryptoService extends Base {

    private static final String ALGORITHM = "AES";
    private static final AESCryptoService INSTANCE = new AESCryptoService();

    private final SecretKey secretKey;
    private boolean isDisableCrypto = true;

    /**
     * Возвращает единственный экземпляр сервиса шифрования AES.
     */
    public static AESCryptoService getInstance() {
        return INSTANCE;
    }

    /**
     * Создаёт сервис и загружает секретный ключ AES из настроенного файла.
     */
    private AESCryptoService() {
        this.secretKey = initSecretKey();
    }

    /**
     * Считывает секретный ключ AES в формате Base64 из файла, указанного в конфигурации.
     */
    private SecretKey initSecretKey() {
        try {
            String keyProperty = config.getCryptoKeyPath();

            if (keyProperty == null || keyProperty.isBlank()) {
                info("Crypto key path is not set; encryption is disabled");
                this.isDisableCrypto = true;
                return null;
            }

            Path keyFilePath = Paths.get(keyProperty);
            if (!Files.exists(keyFilePath)) {
                warn("Crypto key file not found at path={}; encryption is disabled", keyProperty);
                this.isDisableCrypto = true;
                return null;
            }

            String base64Key = new String(Files.readAllBytes(keyFilePath), StandardCharsets.UTF_8);
            byte[] decodedKey = Base64.getDecoder().decode(base64Key.trim());

            this.isDisableCrypto = false;
            info("AES crypto service initialized successfully");
            return new SecretKeySpec(decodedKey, ALGORITHM);

        } catch (Exception e) {
            error("Failed to initialize AES encryption key from file", e);
            this.isDisableCrypto = true;
            return null;
        }
    }

    /**
     * Расшифровывает строку в формате Base64 по алгоритму AES и возвращает исходный текст в UTF-8.
     */
    public String decrypt(String encryptedText) {
        if (isDisableCrypto || secretKey == null || encryptedText == null) {
            debug("Decryption skipped because encryption is disabled or input is null");
            return encryptedText;
        }

        try {
            byte[] decode = Base64.getDecoder().decode(encryptedText.getBytes(StandardCharsets.UTF_8));
            byte[] decryptedBytes = decrypt(decode, secretKey);
            return new String(decryptedBytes, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new RuntimeException("Error during decryption", e);
        }
    }

    /**
     * Шифрует исходную строку по алгоритму AES и кодирует результат в Base64.
     */
    public String encrypt(String decryptedText) {
        if (isDisableCrypto || secretKey == null || decryptedText == null) {
            return decryptedText;
        }

        try {
            byte[] encryptedBytes = encrypt(decryptedText.getBytes(StandardCharsets.UTF_8), secretKey);
            byte[] encode = Base64.getEncoder().encode(encryptedBytes);
            return new String(encode, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new RuntimeException("Error during encryption", e);
        }
    }

    /**
     * Выполняет низкоуровневое дешифрование массива байт алгоритмом AES.
     */
    private byte[] decrypt(byte[] encryptedBytes, SecretKey secretKey)
            throws InvalidKeyException, IllegalBlockSizeException, BadPaddingException, NoSuchPaddingException, NoSuchAlgorithmException {
        Cipher cipher = Cipher.getInstance(ALGORITHM);
        cipher.init(Cipher.DECRYPT_MODE, secretKey);
        return cipher.doFinal(encryptedBytes);
    }

    /**
     * Выполняет низкоуровневое шифрование массива байт алгоритмом AES.
     */
    private byte[] encrypt(byte[] decryptedBytes, SecretKey secretKey)
            throws InvalidKeyException, IllegalBlockSizeException, BadPaddingException, NoSuchPaddingException, NoSuchAlgorithmException {
        Cipher cipher = Cipher.getInstance(ALGORITHM);
        cipher.init(Cipher.ENCRYPT_MODE, secretKey);
        return cipher.doFinal(decryptedBytes);
    }
}
