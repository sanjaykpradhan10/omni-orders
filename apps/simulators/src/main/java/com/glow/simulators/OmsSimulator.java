package com.glow.simulators;

import com.glow.events.EventEnvelope;
import com.glow.events.Shipment;
import com.glow.events.Topics;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequestMapping("/oms/orders")
class OmsSimulator {

    record CreateRequest(String clientReference) {}

    record OmsOrder(String omsOrderId, String clientReference) {}

    private final Chaos chaos;
    private final KafkaTemplate<String, String> kafka;
    private final JsonMapper json;
    private final boolean dedupe;
    private final boolean lookupEnabled;
    private final Map<String, OmsOrder> orders = new ConcurrentHashMap<>();

    OmsSimulator(Chaos chaos, KafkaTemplate<String, String> kafka, JsonMapper json,
            @Value("${oms.dedupe-on-client-reference:false}") boolean dedupe,
            @Value("${oms.lookup-api-enabled:true}") boolean lookupEnabled) {
        this.chaos = chaos;
        this.kafka = kafka;
        this.json = json;
        this.dedupe = dedupe;
        this.lookupEnabled = lookupEnabled;
    }

    @PostMapping
    synchronized OmsOrder createOnce(@RequestBody CreateRequest request) {
        chaos.before("oms");
        OmsOrder order = null;
        if (dedupe) {
            order = find(request.clientReference()).stream().findFirst().orElse(null);
        }
        if (order == null) {
            order = new OmsOrder("OMS-" + UUID.randomUUID(), request.clientReference());
            orders.put(order.omsOrderId(), order);
        }
        chaos.after("oms");
        return order;
    }

    @GetMapping
    List<OmsOrder> lookup(@RequestParam(required = false) String clientReference) {
        if (!lookupEnabled) {
            throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED);
        }
        return find(clientReference);
    }

    private List<OmsOrder> find(String clientReference) {
        return orders.values().stream()
                .filter(o -> clientReference == null || o.clientReference().equals(clientReference))
                .toList();
    }

    /** Shipping is triggered by hand, so the order of events can be controlled. */
    @PostMapping("/{omsOrderId}/ship")
    void ship(@PathVariable String omsOrderId) {
        OmsOrder order = orders.get(omsOrderId);
        if (order == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        var event = EventEnvelope.of("Shipment", order.clientReference(), new Shipment(order.clientReference()));
        kafka.send(Topics.OMS_SHIPMENTS, order.clientReference(), json.writeValueAsString(event)).join();
    }
}
