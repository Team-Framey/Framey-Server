package framey.monitoring.logging;

import ch.qos.logback.classic.PatternLayout;
import ch.qos.logback.classic.spi.ILoggingEvent;

public class MaskingPatternLayout extends PatternLayout {

    @Override
    public String doLayout(final ILoggingEvent event) {
        return SensitiveDataMasker.mask(super.doLayout(event));
    }
}
