package framey.messaging.application.port.out;

public interface JsonPayloadSerializer {

    String serialize(Object payload);
}
