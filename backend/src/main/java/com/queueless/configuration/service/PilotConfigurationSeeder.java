package com.queueless.configuration.service;

import com.queueless.configuration.domain.Counter;
import com.queueless.configuration.domain.QueueServiceEntity;
import com.queueless.configuration.repo.CounterRepository;
import com.queueless.configuration.repo.QueueServiceRepository;
import com.queueless.identity.service.PilotIdentitySeeder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalTime;
import java.util.UUID;

@Component
@Order(2)
public class PilotConfigurationSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(PilotConfigurationSeeder.class);

    public static final UUID PILOT_SERVICE_ID = UUID.fromString("00000000-0000-0000-0000-000000000100");
    public static final UUID PILOT_COUNTER_1_ID = UUID.fromString("00000000-0000-0000-0000-000000001001");
    public static final UUID PILOT_COUNTER_2_ID = UUID.fromString("00000000-0000-0000-0000-000000001002");

    private final QueueServiceRepository serviceRepository;
    private final CounterRepository counterRepository;
    private final Clock clock;
    private final boolean seedPilot;

    public PilotConfigurationSeeder(
            QueueServiceRepository serviceRepository,
            CounterRepository counterRepository,
            Clock clock,
            @Value("${app.seed-pilot.enabled:true}") boolean seedPilot) {
        this.serviceRepository = serviceRepository;
        this.counterRepository = counterRepository;
        this.clock = clock;
        this.seedPilot = seedPilot;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!seedPilot) {
            return;
        }
        if (serviceRepository.count() == 0) {
            QueueServiceEntity doc = new QueueServiceEntity(
                    PILOT_SERVICE_ID,
                    PilotIdentitySeeder.PILOT_DEPT_ID,
                    "Document Collection",
                    "DOC",
                    LocalTime.of(9, 0),
                    LocalTime.of(17, 0),
                    100,
                    180,
                    3,
                    clock.instant());
            serviceRepository.save(doc);

            counterRepository.save(new Counter(PILOT_COUNTER_1_ID, PILOT_SERVICE_ID, "Counter 1", false, null, clock.instant()));
            counterRepository.save(new Counter(PILOT_COUNTER_2_ID, PILOT_SERVICE_ID, "Counter 2", false, null, clock.instant()));
            log.info("Seeded pilot Document Collection service (DOC) with 2 counters.");
        }
    }
}
