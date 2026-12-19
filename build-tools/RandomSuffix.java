import java.security.SecureRandom;

/**
 * 生成 6 位小写字母+数字随机串，由 Maven Antrun 调用。
 * 用法: java RandomSuffix.java
 * 输出: 例如 a3k9z7
 */
public class RandomSuffix {
    public static void main(String[] args) {
        String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
        SecureRandom rnd = new SecureRandom();
        StringBuilder sb = new StringBuilder(6);
        for (int i = 0; i < 6; i++) {
            sb.append(chars.charAt(rnd.nextInt(chars.length())));
        }
        // 不要用 println（会带换行符被 Ant 转成空格），用 print
        System.out.print(sb);
    }
}