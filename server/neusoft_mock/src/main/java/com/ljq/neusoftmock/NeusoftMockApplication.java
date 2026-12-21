package com.ljq.neusoftmock;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class NeusoftMockApplication {
	public static void main(String[] args) {
		SpringApplication.run(NeusoftMockApplication.class, args);
	}
}
