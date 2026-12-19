package org.yeyushengfaning.campuseventandeticketingplatform;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@MapperScan("org.yeyushengfaning.campuseventandeticketingplatform.mapper")
public class CampusEventAndETicketingPlatformApplication {

	public static void main(String[] args) {
		SpringApplication.run(CampusEventAndETicketingPlatformApplication.class, args);
	}

}
