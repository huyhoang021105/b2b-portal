package com.company.report;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;

@SpringBootApplication
public class App {

    public static void main(String[] args) {
        ConfigurableApplicationContext context = SpringApplication.run(App.class, args);
        // One-shot jobs mode (compose service "jobs", JOBS_RUN_EXIT=true): the DailyJobsRunner has
        // already run during startup, so stop instead of staying up like the API process.
        if (context.getEnvironment().getProperty("jobs.run.exit", Boolean.class, false)) {
            System.exit(SpringApplication.exit(context));
        }
    }
}
