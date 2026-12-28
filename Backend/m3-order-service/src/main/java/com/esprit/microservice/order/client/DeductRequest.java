package com.esprit.microservice.order.client;

// Corps envoye a M1 : PUT /api/products/{id}/deduct (contrat de M1 : Documentation/contracts/m1-product-stock)
// - orderId    : id de la commande M3, cle d'idempotence chez M1 (rejouer la meme deduction ne retire pas le stock deux fois)
// - variantSku : la variante exacte (M1 gere le stock par SKU)
// - quantity   : quantite a deduire (>= 1)
// - merchantId : M1 consomme d'abord la reservation de ce marchand, sinon le stock partage
public record DeductRequest(String orderId, String variantSku, int quantity, String merchantId) {
}
