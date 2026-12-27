package com.esprit.microservice.order.client;

// Reponse de M1 (seuls les champs utiles a M3 ; les autres sont ignores)
// duplicate = true : M1 avait deja deduit cette commande, il n'a rien retire de plus
public record DeductResponse(String productId, String variantSku, String orderId, int quantity,
                             String source, boolean duplicate, Integer availableStock) {
}
