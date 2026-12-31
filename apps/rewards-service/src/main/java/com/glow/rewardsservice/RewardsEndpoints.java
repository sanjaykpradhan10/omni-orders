package com.glow.rewardsservice;

import com.glow.events.EventEnvelope;
import com.glow.events.OrderStatusChanged;
import com.glow.events.PayoutResult;
import com.glow.events.Topics;
import graphql.GraphQLError;
import java.time.LocalDate;
import java.util.List;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.GraphQlExceptionHandler;
import org.springframework.graphql.data.method.annotation.MutationMapping;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.graphql.execution.ErrorType;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** GraphQL, Kafka and the manual payout trigger. */
@Controller
class RewardsEndpoints {

    private final EnrollmentService enrollments;
    private final SpendAndPayoutService spend;
    private final JsonMapper json;

    RewardsEndpoints(EnrollmentService enrollments, SpendAndPayoutService spend, JsonMapper json) {
        this.enrollments = enrollments;
        this.spend = spend;
        this.json = json;
    }

    @QueryMapping
    List<EnrollmentService.Offer> offers(@Argument String memberId) {
        return enrollments.offers(memberId);
    }

    @QueryMapping
    EnrollmentService.Eligibility eligibility(@Argument String memberId, @Argument String offerId) {
        return enrollments.eligibility(memberId, offerId);
    }

    @QueryMapping
    EnrollmentService.Enrollment enrollment(@Argument String memberId, @Argument String offerId) {
        return enrollments.enrollment(memberId, offerId);
    }

    @MutationMapping
    EnrollmentService.Enrollment enroll(@Argument String memberId, @Argument String offerId) {
        return enrollments.enroll(memberId, offerId);
    }

    @GraphQlExceptionHandler({MemberDirectory.MemberNotFound.class, IllegalStateException.class})
    GraphQLError refused(RuntimeException e) {
        return GraphQLError.newError().errorType(ErrorType.BAD_REQUEST).message(e.getMessage()).build();
    }

    @KafkaListener(topics = Topics.ORDER_STATUS_CHANGED)
    void orderStatusChanged(String message) {
        var event = json.readValue(message, new TypeReference<EventEnvelope<OrderStatusChanged>>() {});
        spend.track(event.payload(), event.occurredAt());
    }

    @KafkaListener(topics = Topics.PAYOUT_RESULTS)
    void payoutResult(String message) {
        spend.paid(json.readValue(message, new TypeReference<EventEnvelope<PayoutResult>>() {}).payload());
    }

    @PostMapping("/payouts/run")
    @ResponseBody
    void runPayouts(@RequestParam LocalDate asOf) {
        spend.pay(asOf);
    }
}
