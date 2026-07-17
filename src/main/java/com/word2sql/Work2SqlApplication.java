package com.word2sql;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@EnableAsync
@SpringBootApplication
public class Work2SqlApplication {

    public static void main(String[] args) {
        SpringApplication.run(Work2SqlApplication.class, args);
    }
}
