package com.datingapp.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@EntityScan(basePackages = "com.datingapp.backend")
@SpringBootApplication
@EnableScheduling
public class BackendApplication {

	public static void main(String[] args){
		SpringApplication.run(BackendApplication.class, args);
	}

}
