package framey.security.application.port.out.token;

public interface SecretProvider {

    String generate();

    byte[] hash(String secret);
}
