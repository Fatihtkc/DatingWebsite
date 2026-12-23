import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/** Prints the BCrypt hash of each argument, one per line (the same encoder the backend uses). E2E seeding only. */
public class BcryptHash {
    public static void main(String[] args) {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        for (String arg : args) {
            System.out.println(encoder.encode(arg));
        }
    }
}
