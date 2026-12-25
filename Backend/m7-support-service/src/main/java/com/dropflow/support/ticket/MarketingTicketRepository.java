package com.dropflow.support.ticket;

import org.springframework.data.mongodb.repository.MongoRepository;

public interface MarketingTicketRepository extends MongoRepository<MarketingTicket, String> {
}
