package com.nounou.autograder;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point for the Autograder monolith backend application.
 */
@SpringBootApplication
public class AutograderApplication {

    public static void main(String[] args) {
        SpringApplication.run(AutograderApplication.class, args);
    }
}
