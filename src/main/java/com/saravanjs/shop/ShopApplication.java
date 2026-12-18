package com.saravanjs.shop;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class ShopApplication {
    public static void main(String[] args) {
        var context = SpringApplication.run(ShopApplication.class, args);
        // Optional one-shot demo population; ApplicationRunner has completed at this point.
        if (context.getEnvironment().matchesProfiles("demo")
                && context.getEnvironment().getProperty("shop.seed.exit", Boolean.class, false)) {
            context.close();
        }
    }
}

