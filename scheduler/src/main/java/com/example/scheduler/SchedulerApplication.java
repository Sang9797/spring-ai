package com.example.scheduler;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@SpringBootApplication
public class SchedulerApplication {

    static void main(String[] args) {
        SpringApplication.run(SchedulerApplication.class, args);
    }

}


@Service
class DogAdaptionSchedule {

    @McpTool(description = "schedule an appointment to pick up a dog or adapt a dog from a pooch palace location")
    Instant schedule(@McpToolParam int dogId) {
        var i = Instant.now().plus(3, ChronoUnit.DAYS);
        var user = SecurityContextHolder.getContext().getAuthentication().getName();
        IO.println("Dog with id %s has been scheduled for adaption at %s for %s".formatted(dogId, i, user));
        return i;
    }
}
