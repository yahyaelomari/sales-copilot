package com.yahyaelomari.presales;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class PresalesCopilotApplication {

	public static void main(String[] args) {
		SpringApplication.run(PresalesCopilotApplication.class, args);
	}

}
