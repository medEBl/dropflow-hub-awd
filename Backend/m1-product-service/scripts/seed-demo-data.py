"""Charge un jeu de données de démonstration dans M1 pour tester l'API à la main (Swagger UI, curl, Postman).

Tout passe par l'API REST de M1 avec de vrais jetons Keycloak : aucune écriture directe dans MongoDB. Les règles métier
(unicité des SKU, propriété du fournisseur, mouvements de stock, événements RabbitMQ) s'appliquent donc comme en réel.

Rejouable sans doublon : un SKU déjà présent n'est pas recréé ; les réservations portent un Idempotency-Key fixe, les
déductions un orderId fixe, le réapprovisionnement une referenceId fixe. Relancer le script ne duplique rien.

Jeu de données (SKU préfixés « DW- ») :
  - fournisseur1 : 6 produits (dont un brouillon, un archivé, des variantes en stock bas et en rupture) ;
  - un second fournisseur (publié par admin1 avec supplierId) : 2 produits, dont un en EUR → teste l'isolation entre fournisseurs ;
  - des réservations : active, partiellement consommée, consommée, annulée ; une déduction sur le stock partagé ;
    un réapprovisionnement idempotent.

Prérequis : M1 démarré (Config Server, MongoDB, RabbitMQ) et le realm Keycloak « dropwear » avec fournisseur1 et admin1.
Si marchand1 existe (rôle MERCHANT), les réservations sont faites AVEC son jeton ; sinon admin1 réserve pour un marchand
fictif (SEED_MERCHANT_ID, défaut « mrc_demo_001 »).

Usage : python scripts/seed-demo-data.py        (code de sortie 1 si une étape échoue)
Variables : M1_URL (défaut http://localhost:8081), KEYCLOAK_TOKEN_URL (défaut Keycloak local 8180), SEED_MERCHANT_ID.
Les mots de passe de DÉVELOPPEMENT sont lus dans Backend/infrastructure/keycloak/dropwear-realm.json, jamais affichés.
Refuse de s'exécuter si M1_URL n'est pas local.
"""
import base64
import json
import os
import sys
import urllib.error
import urllib.parse
import urllib.request

if hasattr(sys.stdout, 'reconfigure'):          # console Windows (cp1252) : les symboles ✓ ✗ → s'affichent en UTF-8
    sys.stdout.reconfigure(encoding='utf-8', errors='replace')

BASE = os.environ.get('M1_URL', 'http://localhost:8081').rstrip('/')
KC = os.environ.get('KEYCLOAK_TOKEN_URL', 'http://localhost:8180/realms/dropwear/protocol/openid-connect/token')
REALM = os.environ.get('M1_REALM_FILE') or os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', 'infrastructure', 'keycloak', 'dropwear-realm.json')
SUPPLIER_B = 'sup_demo_atlas'
FALLBACK_MERCHANT = os.environ.get('SEED_MERCHANT_ID', 'mrc_demo_001')

if urllib.parse.urlparse(BASE).hostname not in ('localhost', '127.0.0.1', '::1'):
    sys.exit('Refus : ce script de démonstration ne cible que M1 en local (M1_URL doit pointer sur localhost).')

realm = json.load(open(REALM, encoding='utf-8'))
failures = []


def user_token(username):
    pw = [c['value'] for u in realm['users'] if u['username'] == username for c in u['credentials']][0]
    data = urllib.parse.urlencode({'grant_type': 'password', 'client_id': 'dropwear-frontend',
                                   'username': username, 'password': pw}).encode()
    req = urllib.request.Request(KC, data, {'Content-Type': 'application/x-www-form-urlencoded'})
    return json.load(urllib.request.urlopen(req, timeout=20))['access_token']


def claims(token):
    return json.loads(base64.urlsafe_b64decode(token.split('.')[1] + '==='))


def call(method, path, token, body=None, headers=None):
    h = {'Accept': 'application/json', 'Authorization': 'Bearer ' + token}
    data = None
    if body is not None:
        h['Content-Type'] = 'application/json'
        data = json.dumps(body).encode()
    h.update(headers or {})
    req = urllib.request.Request(BASE + path, data, h, method=method)
    try:
        r = urllib.request.urlopen(req, timeout=30)
        status, raw = r.status, r.read()
    except urllib.error.HTTPError as e:
        status, raw = e.code, e.read()
    try:
        parsed = json.loads(raw) if raw else None
    except ValueError:
        parsed = raw.decode(errors='replace')
    return status, parsed


def ok(label, status, body, accepted=(200, 201)):
    if status in accepted:
        return True
    code = body.get('code') if isinstance(body, dict) else None
    failures.append(label)
    print(f'  ✗ {label} → HTTP {status} {code or ""}')
    return False


try:
    SUP = user_token('fournisseur1')
    ADM = user_token('admin1')
except (urllib.error.URLError, OSError, KeyError, IndexError) as e:
    sys.exit(f'Impossible d\'obtenir les jetons fournisseur1/admin1 ({KC}) : {e}')
try:
    MER = user_token('marchand1')
    MERCHANT_ID = claims(MER).get('merchant_id') or claims(MER)['sub']
    MERCHANT_NOTE = 'marchand1 (jeton MERCHANT réel)'
except (urllib.error.URLError, OSError, KeyError, IndexError):
    MER = None
    MERCHANT_ID = FALLBACK_MERCHANT
    MERCHANT_NOTE = f'marchand fictif « {FALLBACK_MERCHANT} » (marchand1 absent de ce Keycloak : réservations faites par admin1)'
# Une déduction est idempotente par orderId : un vrai marchand (jeton) et le marchand fictif doivent avoir des commandes distinctes,
# sinon la 2e série de réservations ne serait jamais consommée.
ORDER_TAG = '-MER' if MER else ''
print(f'M1 : {BASE}\nFournisseur : fournisseur1 · Second fournisseur : {SUPPLIER_B} (via admin1) · Marchand : {MERCHANT_NOTE}\n')


def var(sku, price, stock, threshold=10, **attributes):
    return {'sku': sku, 'attributes': attributes, 'wholesalePrice': price, 'initialStock': stock, 'lowStockThreshold': threshold}


CATALOGUE = [
    dict(owner='A', name='Hoodie Boxy', description='Hoodie coton épais, coupe oversize.', brand='Dropwear', category='HOODIE',
         variants=[var('DW-HOOD-BLK-S', 34.5, 40, size='S', color='Black'), var('DW-HOOD-BLK-M', 34.5, 100, size='M', color='Black'),
                   var('DW-HOOD-BLK-L', 34.5, 60, size='L', color='Black'), var('DW-HOOD-WHT-M', 34.5, 25, size='M', color='White')]),
    dict(owner='A', name='Oversized Tee', description='T-shirt coton 240 g, coupe ample.', brand='Dropwear', category='TSHIRT',
         variants=[var('DW-TEE-BLK-M', 14.9, 200, size='M', color='Black'), var('DW-TEE-BLK-L', 14.9, 150, size='L', color='Black'),
                   var('DW-TEE-WHT-M', 14.9, 8, size='M', color='White')]),          # 8 <= seuil 10 : stock bas
    dict(owner='A', name='Cargo Pants', description='Pantalon cargo coupe droite.', brand='Dropwear', category='PANTS',
         variants=[var('DW-CARGO-KHK-32', 49.0, 45, 5, size='32', color='Khaki'),
                   var('DW-CARGO-KHK-34', 49.0, 0, 5, size='34', color='Khaki')]),  # rupture de stock
    dict(owner='A', name='Beanie Classic', description='Bonnet en maille côtelée.', brand='Dropwear', category='ACCESSORY',
         variants=[var('DW-BEANIE-BLK-OS', 9.9, 500, 50, size='OS', color='Black')]),
    dict(owner='A', name='Varsity Jacket', description='Veste universitaire (pas encore publiée).', brand='Dropwear', category='JACKET',
         publish=False, variants=[var('DW-VARS-NVY-M', 89.0, 30, size='M', color='Navy')]),   # DRAFT
    dict(owner='A', name='Winter Parka', description='Parka d\'hiver (fin de série).', brand='Dropwear', category='JACKET',
         archive=True, variants=[var('DW-PARKA-GRY-L', 120.0, 12, size='L', color='Grey')]),  # ARCHIVED
    dict(owner='B', name='Sneakers Runner', description='Baskets running légères.', brand='Atlas', category='SHOES',
         variants=[var('DW-SNK-RUN-WHT-42', 62.0, 80, size='42', color='White'), var('DW-SNK-RUN-WHT-43', 62.0, 60, size='43', color='White'),
                   var('DW-SNK-RUN-WHT-44', 62.0, 6, size='44', color='White')]),             # 6 <= seuil 10 : stock bas
    dict(owner='B', name='Sunglasses Aviator', description='Lunettes aviateur, importées.', brand='Atlas', category='ACCESSORY',
         currency='EUR', variants=[var('DW-SUN-AVI-GLD', 8.2, 150, 20, color='Gold')]),
]


def lookup(sku):
    status, body = call('GET', '/api/products/sku/' + sku, ADM)
    return body if status == 200 else None


def ensure_product(p):
    tok = SUP if p['owner'] == 'A' else ADM
    first_found = lookup(p['variants'][0]['sku'])
    if first_found:
        pid, state = first_found['productId'], 'déjà présent'
    else:
        body = {k: p[k] for k in ('name', 'description', 'brand', 'category')}
        body.update(currency=p.get('currency', 'TND'), publish=p.get('publish', True),
                    variants=[v for v in p['variants'] if not lookup(v['sku'])])
        if p['owner'] == 'B':
            body['supplierId'] = SUPPLIER_B
        status, resp = call('POST', '/api/products', tok, body)
        if not ok(f'publier {p["name"]}', status, resp):
            return None
        pid, state = resp['id'], 'créé'
    for v in p['variants']:                       # variantes manquantes d'un produit déjà présent
        if not lookup(v['sku']):
            status, resp = call('POST', f'/api/products/{pid}/variants', tok, v)
            if ok(f'ajouter la variante {v["sku"]}', status, resp):
                state += f' + variante {v["sku"]}'
    if p.get('archive'):
        status, resp = call('GET', f'/api/products/{pid}', ADM)
        if status == 200 and resp['status'] != 'ARCHIVED':
            status, resp = call('PATCH', f'/api/products/{pid}/status', tok, {'status': 'ARCHIVED'})
            ok(f'archiver {p["name"]}', status, resp)
            state += ' + archivé'
    print(f'  ✓ {p["name"]:20} {pid}  ({state})')
    return pid


def reserve(pid, sku, qty, hours, key):
    body = {'variantSku': sku, 'reservedQty': qty, 'durationHours': hours}
    status, resp = call('POST', f'/api/products/{pid}/reserve', MER or ADM,
                        body if MER else dict(body, merchantId=MERCHANT_ID), {'Idempotency-Key': key})
    return resp if ok(f'réserver {qty} × {sku}', status, resp) else None


def deduct(pid, order_id, sku, qty, reservation_id=None):
    body = {'orderId': order_id, 'variantSku': sku, 'quantity': qty}
    if reservation_id:
        body['reservationId'] = reservation_id
    status, resp = call('PUT', f'/api/products/{pid}/deduct', ADM, body)
    return resp if ok(f'déduire {qty} × {sku} ({order_id})', status, resp) else None


print('Produits')
ids = {}
for product in CATALOGUE:
    ids[product['name']] = ensure_product(product)

print('\nStock et réservations')
reservations = []
hood, tee, cargo, beanie, sneakers = (ids[n] for n in ('Hoodie Boxy', 'Oversized Tee', 'Cargo Pants', 'Beanie Classic', 'Sneakers Runner'))
if all((hood, tee, cargo, beanie, sneakers)):
    r = reserve(hood, 'DW-HOOD-BLK-M', 10, 24, 'seed-res-hood-m')
    if r:
        reservations.append(('active', hood, r['reservationId']))
        print(f'  ✓ 10 × DW-HOOD-BLK-M réservés (24 h)            {r["reservationId"]}  [{r["status"]}]')

    r = reserve(tee, 'DW-TEE-BLK-M', 5, 48, 'seed-res-tee-m')
    if r:
        d = deduct(tee, f'SEED-ORD-0001{ORDER_TAG}', 'DW-TEE-BLK-M', 3, r['reservationId'])
        reservations.append(('partiellement consommée (3/5)', tee, r['reservationId']))
        print(f'  ✓ 5 × DW-TEE-BLK-M réservés, 3 déduits (SEED-ORD-0001{ORDER_TAG})  {r["reservationId"]}' + ('  (rejeu)' if d and d['duplicate'] else ''))

    r = reserve(beanie, 'DW-BEANIE-BLK-OS', 6, 48, 'seed-res-beanie')
    if r:
        d = deduct(beanie, f'SEED-ORD-0002{ORDER_TAG}', 'DW-BEANIE-BLK-OS', 6, r['reservationId'])
        reservations.append(('consommée', beanie, r['reservationId']))
        print(f'  ✓ 6 × DW-BEANIE-BLK-OS réservés puis déduits (SEED-ORD-0002{ORDER_TAG})  {r["reservationId"]}' + ('  (rejeu)' if d and d['duplicate'] else ''))

    r = reserve(cargo, 'DW-CARGO-KHK-32', 4, 48, 'seed-res-cargo')
    if r:
        status, cur = call('GET', f'/api/products/{cargo}/reservations/{r["reservationId"]}', ADM)
        if status == 200 and cur['status'] == 'ACTIVE':
            status, resp = call('DELETE', f'/api/products/{cargo}/reservations/{r["reservationId"]}', ADM)
            ok('annuler la réservation Cargo', status, resp, (200, 204))
        reservations.append(('annulée', cargo, r['reservationId']))
        print(f'  ✓ 4 × DW-CARGO-KHK-32 réservés puis annulés        {r["reservationId"]}')

    d = deduct(sneakers, 'SEED-ORD-0003', 'DW-SNK-RUN-WHT-42', 2)
    if d:
        print(f'  ✓ 2 × DW-SNK-RUN-WHT-42 déduits du stock partagé (SEED-ORD-0003, source {d["source"]})' + ('  (rejeu)' if d['duplicate'] else ''))

    status, resp = call('PUT', f'/api/products/{hood}/restock', SUP,
                        {'variantSku': 'DW-HOOD-BLK-S', 'quantity': 10, 'referenceId': 'SEED-RET-0001'})
    if ok('réapprovisionner DW-HOOD-BLK-S', status, resp):
        print(f'  ✓ +10 × DW-HOOD-BLK-S (référence SEED-RET-0001, idempotent)' + ('  (rejeu : rien ajouté)' if resp['duplicate'] else ''))
else:
    print('  (étapes sautées : certains produits n\'ont pas pu être créés)')

print('\nÉtat final (vue ADMIN)')
for product in CATALOGUE:
    pid = ids[product['name']]
    if not pid:
        continue
    status, p = call('GET', f'/api/products/{pid}', ADM)
    if status != 200:
        continue
    print(f'  {pid}  {p["status"]:8} {p["currency"]}  {p["name"]}  [fournisseur {p["supplierId"][:12]}…]')
    for v in p['variants']:
        flag = '  ← rupture' if v['availableStock'] == 0 else ('  ← stock bas' if v['availableStock'] <= v['lowStockThreshold'] else '')
        print(f'      {v["sku"]:20} physique {v["physicalStock"]:4}  réservé {v["reservedStock"]:3}  dispo {v["availableStock"]:4}{flag}')

if reservations:
    print('\nRéservations')
    for label, pid, rid in reservations:
        status, r = call('GET', f'/api/products/{pid}/reservations/{rid}', ADM)
        if status == 200:
            print(f'  {rid}  {r["status"]:9} {r["variantSku"]:18} {r["reservedQty"]} réservés / {r["consumedQty"]} consommés / {r["releasedQty"]} libérés   ({label})')

status, page = call('GET', '/api/products?size=1', ADM)
if status == 200:
    print(f'\nCatalogue actif : {page["totalElements"]} produits (les brouillons et archivés ne sont pas comptés par la liste par défaut ; ce jeu en contient {len(CATALOGUE)})')
print('\n' + ('✓ Jeu de données prêt.' if not failures else f'✗ {len(failures)} étape(s) en échec : ' + '; '.join(failures)))
sys.exit(1 if failures else 0)
