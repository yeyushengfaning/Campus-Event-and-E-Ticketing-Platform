package org.yeyushengfaning.campuseventandeticketingplatform.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private Upload upload = new Upload();
    private Ai ai = new Ai();
    private Registration registration = new Registration();

    @Data
    public static class Upload {
        private String dir = "./uploads";
    }

    @Data
    public static class Ai {
        private String apiKey = "";
    }

    @Data
    public static class Registration {
        private int orderExpireMinutes = 15;
        private int reminderAdvanceMinutes = 120;
    }
}
