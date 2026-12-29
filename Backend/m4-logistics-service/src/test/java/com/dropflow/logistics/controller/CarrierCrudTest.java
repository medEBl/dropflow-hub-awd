package com.dropflow.logistics.controller;

import com.dropflow.logistics.entity.Carrier;
import com.dropflow.logistics.enums.CarrierType;
import com.dropflow.logistics.dto.CollectRequest;
import com.dropflow.logistics.dto.PackRequest;
import com.dropflow.logistics.enums.PickupStatus;
import com.dropflow.logistics.event.OrderConfirmedEvent;
import com.dropflow.logistics.repository.CarrierRepository;
import com.dropflow.logistics.repository.ShipmentRepository;
import com.dropflow.logistics.service.LogisticsService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** CRUD des transporteurs : codes HTTP et règles (nom unique, pas de suppression s'il est utilisé). */
@SpringBootTest(properties = {"dropflow.security.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:logistics_carriers;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH"})
@AutoConfigureMockMvc
class CarrierCrudTest {

    private static final String URL = "/api/logistics/carriers";

    @Autowired private MockMvc mvc;
    @Autowired private CarrierRepository carriers;
    @Autowired private ShipmentRepository shipments;
    @Autowired private LogisticsService logistics;
    @MockitoBean private RabbitTemplate rabbitTemplate;

    @BeforeEach
    void clean() {
        shipments.deleteAll();
        carriers.deleteAll();
    }

    @Test
    void createReadUpdateDelete() throws Exception {
        String created = mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\" Rapid-Poste \"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.name").value("Rapid-Poste"))
                .andExpect(jsonPath("$.apiType").value("MANUAL"))
                .andReturn().getResponse().getContentAsString();
        String one = URL + "/" + JsonPath.read(created, "$.id");

        mvc.perform(put(one).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Rapid-poste\",\"apiType\":\"API\"}"))
                .andExpect(status().isOk());
        mvc.perform(get(one)).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Rapid-poste")).andExpect(jsonPath("$.apiType").value("API"));
        mvc.perform(get(URL)).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(delete(one)).andExpect(status().isNoContent());
        mvc.perform(get(one)).andExpect(status().isNotFound());
        mvc.perform(delete(one)).andExpect(status().isNotFound());
    }

    @Test
    void invalidOrDuplicateNameIsRefused() throws Exception {
        carriers.save(new Carrier("Aramex", CarrierType.MANUAL));
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.name").exists());
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"ARAMEX\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void carrierOfAParcelCannotBeDeleted() throws Exception {
        logistics.createShipmentForOrder(new OrderConfirmedEvent("ORDER_CONFIRMED", 7L, "mrc_007", "prd_1", "SKU-1", null,
                new BigDecimal("50.00"), null));
        var pickup = logistics.listPickups(PickupStatus.TO_COLLECT).get(0);
        logistics.collect(pickup.id(), new CollectRequest(null, true, null));
        logistics.pack(pickup.parcelId(), new PackRequest("logistic1", "Aramex", 450, null, null));

        mvc.perform(delete(URL + "/" + carriers.findByNameIgnoreCase("aramex").orElseThrow().getId()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.title").value("Conflict"));
    }
}
