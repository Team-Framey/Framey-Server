package framey.security.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "framey.auth.visitor")
public record VisitorAccessProperties(@DefaultValue List<String> paths) {
}
