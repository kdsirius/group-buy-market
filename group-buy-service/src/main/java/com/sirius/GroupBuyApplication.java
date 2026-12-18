package com.sirius;

import org.springframework.beans.factory.annotation.Configurable;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication
@Configurable
public class GroupBuyApplication {

    public static void main(String[] args){
        SpringApplication.run(GroupBuyApplication.class);
    }

}
