package ru.itone.illya4gurenko;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.itone.illya4gurenko.config.Base;
import ru.itone.illya4gurenko.security.AESCryptoService;

import java.util.Scanner;

/**
 * Вспомогательное консольное приложение для ручного шифрования и дешифрования строк по алгоритму AES.
 */
public class CryptoApp extends Base {

    private static final Logger log = LoggerFactory.getLogger(CryptoApp.class);

    /**
     * Запускает интерактивный цикл шифрования и дешифрования введённых значений.
     */
    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);
        AESCryptoService crypto = getCryptoService();

        while (true) {
            log.info("Select mode: 1 - encrypt, 2 - decrypt, 0 - exit");
            String cmd = scanner.nextLine();

            if ("1".equals(cmd)) {
                log.info("Enter plaintext value to encrypt");
                String encrypted = crypto.encrypt(scanner.nextLine());
                log.info("Encrypted result=[{}]", encrypted);
            } else if ("2".equals(cmd)) {
                log.info("Enter Base64 ciphertext to decrypt");
                String decrypted = crypto.decrypt(scanner.nextLine());
                log.info("Decryption completed, length={}", decrypted != null ? decrypted.length() : 0);
            } else if ("0".equals(cmd)) {
                log.info("Exiting CryptoApp");
                break;
            }
        }
    }
}
