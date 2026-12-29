// Remplit DropFlow avec des exemples realistes : produits, boutiques, commandes, appels, livraisons,
// virements, echanges et tickets. Tout passe par la Gateway, avec les comptes de test, comme de vrais utilisateurs :
// les regles de chaque service s'appliquent, et aucune base n'est modifiee directement.
//
//   node Backend/demo-data/seed.mjs
//
// A lancer une seule fois, quand tous les services sont demarres. Node 18 ou plus, rien a installer.
import { createHmac, randomUUID } from "node:crypto";

const GATEWAY = process.env.GATEWAY_URL ?? "http://localhost:8080";
const KEYCLOAK = process.env.KEYCLOAK_URL ?? "http://localhost:8180";
const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

// ---------- appels HTTP ----------

async function http(method, path, { body, raw, token, headers } = {}) {
  const res = await fetch(`${GATEWAY}/api/${path}`, {
    method,
    headers: { "Content-Type": "application/json", ...(token && { Authorization: `Bearer ${token}` }), ...headers },
    body: raw ?? (body === undefined ? undefined : JSON.stringify(body)),
  });
  const text = await res.text();
  let data = text;
  try { data = text ? JSON.parse(text) : null; } catch { /* reponse en texte */ }
  return { status: res.status, ok: res.ok, data };
}

async function call(method, path, token, body, headers) {
  const res = await http(method, path, { token, body, headers });
  if (!res.ok) throw new Error(`${method} /api/${path} -> ${res.status} ${JSON.stringify(res.data)}`);
  return res.data;
}

async function login(username) {
  const res = await fetch(`${KEYCLOAK}/realms/dropflow/protocol/openid-connect/token`, {
    method: "POST",
    body: new URLSearchParams({ grant_type: "password", client_id: "dropflow-swagger", username, password: username }),
  });
  if (!res.ok) throw new Error(`Connexion ${username} refusee par Keycloak (${res.status})`);
  return (await res.json()).access_token;
}

/** Les services se parlent par RabbitMQ : on attend le resultat au lieu de supposer qu'il est deja la. */
async function until(what, read, seconds = 40) {
  for (let i = 0; i < seconds * 2; i++) {
    const value = await read();
    if (value) return value;
    await wait(500);
  }
  throw new Error(`Rien apres ${seconds} s : ${what}`);
}

// ---------- donnees ----------

const IMG = "https://cdn.dummyjson.com/product-images/";
// nom, categorie, photo, description, prix de gros, prix de vente, variantes [sku, taille, stock], en vente
const PRODUCTS = [
  ["Hoodie noir", "Mode", null, "Sweat à capuche chaud et confortable.", 34.5, 59, [["HOODIE-NOIR-M", "M", 50]]],
  ["Lampe de table", "Maison", "home-decoration/table-lamp", "Lumière douce, idéale pour le chevet.", 38, 79, [["LAMPE-TABLE", null, 60]]],
  ["Pot de fleurs", "Maison", "home-decoration/plant-pot", "Pot décoratif pour l'intérieur.", 12, 29, [["POT-FLEURS", null, 80]]],
  ["Cadre photo arbre familial", "Maison", "home-decoration/family-tree-photo-frame", "Cadre mural pour les photos de famille.", 22, 49, [["CADRE-ARBRE", null, 45]]],
  ["Planche à découper", "Cuisine", "kitchen-accessories/chopping-board", "Planche solide et facile à laver.", 14, 32, [["PLANCHE-BOIS", null, 70]]],
  ["Mixeur plongeant", "Cuisine", "kitchen-accessories/hand-blender", "Pour soupes, sauces et smoothies.", 42, 89, [["MIXEUR-MAIN", null, 40]]],
  ["Boîte à repas", "Cuisine", "kitchen-accessories/lunch-box", "Se glisse dans le sac pour le bureau ou l'école.", 9.5, 25, [["LUNCH-BOX", null, 120]]],
  ["Étagère à épices", "Cuisine", "kitchen-accessories/spice-rack", "Range toutes les épices à portée de main.", 19, 45, [["ETAGERE-EPICES", null, 35]]],
  ["Montre bracelet cuir", "Mode", "mens-watches/brown-leather-belt-watch", "Montre homme, bracelet brun.", 45, 99, [["MONTRE-CUIR", null, 50]]],
  ["Sac à dos blanc", "Mode", "womens-bags/white-faux-leather-backpack", "Simili cuir, plusieurs poches.", 48, 109, [["SAC-DOS-BLANC", null, 30]]],
  ["Sac à main noir", "Mode", "womens-bags/women-handbag-black", "Élégant pour tous les jours.", 39, 85, [["SAC-MAIN-NOIR", null, 40]]],
  ["Lunettes de soleil", "Mode", "sunglasses/classic-sun-glasses", "Forme classique, monture légère.", 11, 35, [["LUNETTES-CLASSIC", null, 100]]],
  ["Chemise à carreaux", "Mode", "mens-shirts/man-plaid-shirt", "Chemise homme en coton.", 27, 59, [["CHEMISE-M", "M", 40], ["CHEMISE-L", "L", 40], ["CHEMISE-XL", "XL", 8]]],
  ["Robe grise", "Mode", "tops/gray-dress", "Robe simple et confortable.", 33, 75, [["ROBE-S", "S", 25], ["ROBE-M", "M", 25]]],
  ["Perche à selfie", "High-tech", "mobile-accessories/selfie-stick-monopod", "Légère et extensible.", 13, 35, [["PERCHE-SELFIE", null, 0]]],
  ["Ballon de basket", "Sport", "sports-accessories/basketball", "Bonne prise en main, intérieur et extérieur.", 18, 42, [["BALLON-BASKET", null, 55]]],
  ["Raquette de tennis", "Sport", "sports-accessories/tennis-racket", "Pour débuter ou s'entraîner.", 36, 79, [["RAQUETTE-TENNIS", null, 20]], false],
];

const MEHDI = "mrc_007";  // merchant1
const NOUR = "mrc_008";   // merchant2
// client, adresse, ville, vendeur, articles, recue par la boutique (sinon saisie a la main), etape atteinte
const ORDERS = [
  ["Yasmine Trabelsi", "14 avenue Habib Bourguiba", "Tunis", MEHDI, { "LAMPE-TABLE": 1, "POT-FLEURS": 2 }, false, "delivered"],
  ["Ahmed Ben Salah", "8 rue de Carthage", "Sousse", MEHDI, { "MONTRE-CUIR": 1 }, true, "delivered"],
  ["Mariem Khelifi", "22 rue Ibn Khaldoun", "Sfax", MEHDI, { "SAC-DOS-BLANC": 1, "LUNETTES-CLASSIC": 1 }, false, "delivered"],
  ["Sami Bouzid", "5 cité El Ghazala", "Ariana", MEHDI, { "CHEMISE-M": 2 }, false, "delivered"],
  ["Leila Hammami", "31 avenue de la Liberté", "Bizerte", MEHDI, { "MIXEUR-MAIN": 1, "LUNCH-BOX": 3 }, true, "delivered"],
  ["Nadia Cherif", "9 rue des Orangers", "Nabeul", NOUR, { "ROBE-M": 1, "SAC-MAIN-NOIR": 1 }, false, "delivered"],
  ["Walid Gharbi", "17 rue de Palestine", "Monastir", NOUR, { "BALLON-BASKET": 2 }, true, "delivered"],
  ["Rim Sassi", "3 rue du Lac", "Tunis", NOUR, { "ETAGERE-EPICES": 1, "PLANCHE-BOIS": 1 }, false, "delivered"],
  ["Omar Jebali", "40 route de Gabès", "Sfax", MEHDI, { "CHEMISE-L": 1, "LUNETTES-CLASSIC": 1 }, false, "shipped"],
  ["Hela Mejri", "12 rue des Jasmins", "Kairouan", NOUR, { "SAC-MAIN-NOIR": 1 }, false, "shipped"],
  ["Karim Ayari", "6 rue de Marseille", "Tunis", MEHDI, { "LAMPE-TABLE": 2 }, true, "packed"],
  ["Sonia Dridi", "19 avenue Farhat Hached", "Gabès", NOUR, { "ROBE-S": 1 }, false, "collected"],
  ["Mehdi Louati", "25 rue de Sparte", "Sousse", MEHDI, { "CADRE-ARBRE": 1, "POT-FLEURS": 1 }, false, "confirmed"],
  ["Asma Riahi", "2 rue Ali Belhouane", "Mahdia", NOUR, { "LUNCH-BOX": 2 }, true, "confirmed"],
  ["Fares Zouari", "11 rue de Rome", "Ben Arous", MEHDI, { "MONTRE-CUIR": 1 }, false, "failed"],
  ["Ines Tlili", "7 rue El Jazira", "Tunis", MEHDI, { "SAC-DOS-BLANC": 1 }, false, "refused"],
  ["Bilel Nasri", "28 cité Olympique", "Gafsa", NOUR, { "BALLON-BASKET": 1 }, false, "refused"],
  ["Olfa Kacem", "16 rue de Tolède", "Tunis", MEHDI, { "ETAGERE-EPICES": 1 }, true, "noAnswer"],
  ["Anis Mansouri", "33 avenue de Paris", "Béja", NOUR, { "PLANCHE-BOIS": 2 }, false, "noAnswer"],
  ["Salma Rezgui", "4 rue du Golfe", "Hammamet", MEHDI, { "LUNETTES-CLASSIC": 2 }, true, "toCall"],
  ["Hichem Baccar", "21 rue de Hollande", "Sfax", MEHDI, { "CHEMISE-M": 1, "CHEMISE-L": 1 }, false, "toCall"],
  ["Dorra Feki", "10 rue Mongi Slim", "Zaghouan", NOUR, { "MIXEUR-MAIN": 1 }, true, "toCall"],
];
const WITH_PARCEL = ["confirmed", "collected", "packed", "shipped", "delivered", "failed"];
const CARRIERS = ["Aramex Tunisie", "Rapid-Poste", "First Delivery"];

// ---------- etapes ----------

async function connect() {
  const names = { admin: "admin1", agent: "agent1", logistics: "logistic1", finance: "finance1", support: "support1", supplier: "supplier1", [MEHDI]: "merchant1", [NOUR]: "merchant2" };
  const tokens = {};
  for (const [key, username] of Object.entries(names)) tokens[key] = await login(username);
  return tokens;
}

/** Tout doit repondre AVANT de creer quoi que ce soit, sinon les exemples resteraient a moitie faits. */
async function checkServices(t) {
  const paths = { M1: "products?size=1", M2: "integrations/shops", M3: "orders", M4: "logistics/parcels", M5: "payouts", M6: "exchanges", M7: "support/tickets" };
  for (const [name, path] of Object.entries(paths)) {
    const { status } = await http("GET", path, { token: t.admin });
    if (status !== 200) throw new Error(`${name} ne repond pas par la Gateway (/api/${path} -> ${status}). Attendre une minute, puis relancer.`);
  }
  const { content } = await call("GET", "products?size=100", t.admin);
  if (content.some((p) => p.variants.some((v) => v.sku === "LAMPE-TABLE"))) {
    throw new Error("Les exemples existent deja : rien n'a ete ajoute.");
  }
}

async function createProducts(t) {
  const catalog = {};
  for (const [name, category, photo, description, cost, price, variants, publish = true] of PRODUCTS) {
    const product = await call("POST", "products", t.supplier, {
      name, category, description, currency: "TND", publish,
      ...(photo && { imageUrl: `${IMG}${photo}/thumbnail.webp` }),
      variants: variants.map(([sku, size, initialStock]) => ({ sku, attributes: size ? { size } : {}, wholesalePrice: cost, initialStock, lowStockThreshold: 10 })),
    });
    for (const [sku] of variants) catalog[sku] = { productId: product.id, cost, price };
  }
  return catalog;
}

async function connectShops(t) {
  const shops = {};
  for (const [merchant, name, platform, domain] of [[MEHDI, "Mehdi Shop", "SHOPIFY", "mehdi-shop.myshopify.com"], [NOUR, "Nour Boutique", "WOOCOMMERCE", "nour-boutique.example"]]) {
    const { shop, webhookSecret } = await call("POST", "integrations/shops", t[merchant], { name, platform, domain });
    shops[merchant] = { id: shop.id, secret: webhookSecret, platform };
  }
  return shops;
}

/** Meme message, meme signature que la vraie boutique : M2 le verifie, puis M3 recoit la commande par RabbitMQ. */
async function sendWebhook(shop, number, order, catalog) {
  const [name, address, city, , items] = order;
  const phone = phoneOf(number);
  const lines = Object.entries(items).map(([sku, quantity]) => ({ sku, name: sku, title: sku, quantity, price: String(catalog[sku].price) }));
  const [first_name, ...rest] = name.split(" ");
  const contact = { first_name, last_name: rest.join(" "), phone, address_1: address, city };
  const shopify = shop.platform === "SHOPIFY";
  const payload = shopify
    ? { id: 74100 + number, currency: "TND", total_price: String(totalOf(items, catalog)), payment_gateway_names: ["Cash on Delivery (COD)"], shipping_address: { name, phone, address1: address, city }, line_items: lines }
    : { id: 74100 + number, currency: "TND", total: String(totalOf(items, catalog)), payment_method: "cod", billing: contact, shipping: contact, line_items: lines };
  const raw = JSON.stringify(payload);
  const signature = createHmac("sha256", shop.secret).update(raw).digest("base64");
  const res = await http("POST", `webhooks/${shop.id}/orders`, { raw, headers: { [shopify ? "X-Shopify-Hmac-Sha256" : "X-WC-Webhook-Signature"]: signature } });
  if (!res.ok) throw new Error(`Commande de boutique refusee : ${res.status} ${JSON.stringify(res.data)}`);
}

const phoneOf = (number) => `+216200001${String(number).padStart(2, "0")}`;
const totalOf = (items, catalog) => Object.entries(items).reduce((sum, [sku, quantity]) => sum + catalog[sku].price * quantity, 0);

async function createOrders(t, catalog, shops) {
  const created = [];
  for (const [index, order] of ORDERS.entries()) {
    const [fullName, address, city, merchantId, items, fromShop, stage] = order;
    const phone = phoneOf(index + 1);
    let id;
    if (fromShop) {
      await sendWebhook(shops[merchantId], index + 1, order, catalog);
      id = await until(`commande de ${fullName} dans M3`, async () => (await call("GET", "orders", t.admin)).find((o) => o.customer?.phone === phone)?.id);
    } else {
      ({ id } = await call("POST", "orders", t[merchantId], {
        merchantId, customer: { fullName, phone, address, city },
        items: Object.entries(items).map(([sku, quantity]) => ({ productId: catalog[sku].productId, variantSku: sku, quantity, supplierPrice: catalog[sku].cost, sellingPrice: catalog[sku].price })),
      }));
    }
    created.push({ id, fullName, address, merchantId, items, stage, total: totalOf(items, catalog) });
  }
  return created;
}

async function callCustomers(t, orders) {
  for (const { id, address, stage } of orders) {
    if (stage === "toCall") continue;
    await call("POST", `orders/${id}/calls`, t.agent, { outcome: stage === "noAnswer" ? "NO_ANSWER" : "ANSWERED" });
    if (stage === "refused") await call("PUT", `orders/${id}/cancel`, t.agent, { reason: "Le client a changé d'avis" });
    if (WITH_PARCEL.includes(stage)) await call("PUT", `orders/${id}/confirm`, t.agent, { verifiedAddress: address, notes: "Appeler avant de passer" });
  }
}

async function deliverParcels(t, orders) {
  for (const [index, { id, stage, total }] of orders.entries()) {
    if (!WITH_PARCEL.includes(stage)) continue;
    const parcel = await until(`colis de la commande ${id} dans M4`, async () => (await call("GET", "logistics/parcels", t.logistics)).find((p) => p.orderId === id));
    if (stage === "confirmed") continue;
    for (const pickup of await call("GET", "logistics/pickups?status=TO_COLLECT", t.logistics)) {
      if (pickup.parcelId === parcel.id) await call("PUT", `logistics/pickups/${pickup.id}/collect`, t.logistics, { productAvailable: true });
    }
    if (stage === "collected") continue;
    await call("POST", `logistics/parcels/${parcel.id}/pack`, t.logistics, { logisticsAgentId: "logistic1", carrierName: CARRIERS[index % 3], packageWeightGrams: 350 + 90 * (index % 6) });
    if (stage === "packed") continue;
    await call("PUT", `logistics/parcels/${parcel.id}/ship`, t.logistics, {});
    if (stage === "delivered") await call("PUT", `logistics/parcels/${parcel.id}/deliver`, t.logistics, { codCollected: total });
    if (stage === "failed") await call("PUT", `logistics/parcels/${parcel.id}/fail`, t.logistics, { reason: "Client absent à l'adresse" });
  }
  // M4 previent M3 (commande terminee) et M5 (argent partage)
  const delivered = orders.filter((o) => o.stage === "delivered");
  await until("commandes livrees terminees dans M3", async () => {
    const all = await call("GET", "orders?status=CLOSED", t.admin);
    return delivered.every((o) => all.some((x) => x.id === o.id));
  });
  await until("argent des vendeurs dans M5", async () => {
    for (const merchant of [MEHDI, NOUR]) {
      const history = await http("GET", `transactions/merchant/${merchant}/history`, { token: t.admin });
      const paid = new Set((Array.isArray(history.data) ? history.data : []).map((m) => m.orderId));
      if (!delivered.filter((o) => o.merchantId === merchant).every((o) => paid.has(o.id))) return false;
    }
    return true;
  });
}

async function requestPayouts(t) {
  for (const [merchant, amount, decision, note] of [[MEHDI, 150, "approve", "Virement effectué"], [MEHDI, 90], [NOUR, 60, "reject", "RIB incomplet, merci de le corriger"], [NOUR, 50]]) {
    const { id } = await call("POST", "payouts", t[merchant], { amount, paymentMethod: "BANK_TRANSFER", paymentDetails: "Compte de démonstration", idempotencyKey: randomUUID() });
    if (decision) await call("PUT", `payouts/${id}/${decision}`, t.finance, { note });
  }
}

async function requestExchanges(t, orders, catalog) {
  const request = async (customer, sku, reason, description) => {
    const order = orders.find((o) => o.fullName === customer);
    const productId = catalog[sku].productId;
    const { id } = await call("POST", "exchanges", t[order.merchantId], { orderId: String(order.id), productId, returnedSku: sku, merchantId: order.merchantId, reason, description, quantity: 1, replacementProductId: productId });
    return id;
  };
  const inspect = (id, itemCondition, notes) => call("POST", `exchanges/${id}/inspect`, t.logistics, { itemCondition, restockEligible: false, notes });

  const watch = await request("Ahmed Ben Salah", "MONTRE-CUIR", "DEFECTIVE", "La montre s'arrête après une heure.");
  await inspect(watch, "DEFECTIVE", "Panne confirmée");
  await call("PUT", `exchanges/${watch}/approve`, t.admin, { comment: "Remplacement accepté" });
  const bag = await request("Nadia Cherif", "SAC-MAIN-NOIR", "DAMAGED_IN_TRANSIT", "Une anse est arrivée abîmée.");
  await inspect(bag, "DAMAGED_BY_CUSTOMER", "Traces d'utilisation");
  await call("PUT", `exchanges/${bag}/reject`, t.admin, { reason: "Article abîmé après la livraison" });
  await inspect(await request("Leila Hammami", "MIXEUR-MAIN", "DEFECTIVE", "Le mixeur ne démarre pas."), "DEFECTIVE", "Ne s'allume pas");
  await request("Mariem Khelifi", "SAC-DOS-BLANC", "OTHER", "La cliente a reçu un sac avec une couture ouverte.");
}

async function askForAdvice(t) {
  const ask = async (merchant, platform, subject, message, dailyBudget) => (await call("POST", "support/tickets", t[merchant], { platform, subject, message, dailyBudget })).id;
  const reply = (id, message) => call("PUT", `support/tickets/${id}/reply`, t.support, { message });

  await reply(await ask(MEHDI, "FACEBOOK", "Beaucoup de clics, peu de commandes", "Ma publicité pour la lampe a 900 clics mais seulement 4 commandes. Que faire ?", 40),
    "Ajoutez le prix et la livraison dans l'annonce, et une photo de la lampe allumée. Testez pendant 3 jours.");
  const dress = await ask(NOUR, "INSTAGRAM", "Quel public pour la robe grise ?", "Je veux vendre la robe dans les grandes villes. Quel âge choisir ?", 25);
  await reply(dress, "Commencez par les femmes de 22 à 40 ans à Tunis, Sfax et Sousse.");
  await call("PUT", `support/tickets/${dress}/close`, t[NOUR], {});
  await ask(MEHDI, "TIKTOK", "Idée de vidéo pour la montre", "Quel format marche le mieux pour présenter une montre ?", 30);
}

async function reserveStock(t, catalog) {
  for (const [merchant, sku, reservedQty] of [[MEHDI, "LAMPE-TABLE", 10], [NOUR, "SAC-MAIN-NOIR", 5]]) {
    await call("POST", `products/${catalog[sku].productId}/reserve`, t[merchant], { variantSku: sku, reservedQty, durationHours: 72 }, { "Idempotency-Key": randomUUID() });
  }
}

// ---------- programme ----------

async function step(label, action) {
  process.stdout.write(`${label}... `);
  const result = await action();
  console.log("OK");
  return result;
}

try {
  const t = await step("Connexion des comptes de test", connect);
  await step("Verification des 7 modules", () => checkServices(t));
  const catalog = await step(`${PRODUCTS.length} produits (M1)`, () => createProducts(t));
  const shops = await step("2 boutiques (M2)", () => connectShops(t));
  const orders = await step(`${ORDERS.length} commandes (M2, M3)`, () => createOrders(t, catalog, shops));
  await step("Appels et confirmations (M3, M1)", () => callCustomers(t, orders));
  await step("Colis et livraisons (M4, M3, M5)", () => deliverParcels(t, orders));
  await step("4 virements (M5)", () => requestPayouts(t));
  await step("4 echanges (M6)", () => requestExchanges(t, orders, catalog));
  await step("3 tickets de conseil (M7)", () => askForAdvice(t));
  await step("2 reservations de stock (M1)", () => reserveStock(t, catalog));
  console.log(`\nTermine. Ouvrir http://localhost:3000
Pour la demonstration (agent1 ecrit les references a la main) :
  Reference du produit     : ${catalog["HOODIE-NOIR-M"].productId}
  Reference de la variante : HOODIE-NOIR-M   (prix de gros 34.5, prix de vente 59, stock 50)`);
} catch (error) {
  console.log("ARRET");
  console.error(error.message === "fetch failed" ? "Connexion impossible : la Gateway (8080) ou Keycloak (8180) n'est pas demarre." : error.message);
  process.exitCode = 1;
}
