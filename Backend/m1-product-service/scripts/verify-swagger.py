"""Exécute TOUTES les opérations documentées dans le Swagger de M1 (rôles réels, jetons Keycloak réels) et compare
chaque réponse au contrat publié : code HTTP attendu, code documenté, corps conforme au schéma.

Prérequis : M1 démarré (avec Config Server, MongoDB, RabbitMQ) et un Keycloak contenant le realm « dropwear » à jour
(utilisateurs fournisseur1, marchand1, admin1, client1 ; client de service order-service). Python 3, aucune dépendance.
Usage : python scripts/verify-swagger.py      (code de sortie 1 s'il y a au moins un écart)
"""
import json, os, sys, time, urllib.request, urllib.parse, urllib.error

# Paramétrable par variables d'environnement (valeurs par défaut = docker-compose du projet).
#   M1_URL              : M1 (défaut http://localhost:8081)
#   KEYCLOAK_TOKEN_URL  : endpoint de jeton du realm (défaut http://localhost:8180/realms/dropwear/protocol/openid-connect/token)
# Les comptes et secrets de DÉVELOPPEMENT sont lus dans Backend/infrastructure/keycloak/dropwear-realm.json (jamais affichés).
BASE = os.environ.get('M1_URL', 'http://localhost:8081')
KC = os.environ.get('KEYCLOAK_TOKEN_URL', 'http://localhost:8180/realms/dropwear/protocol/openid-connect/token')
REALM = os.environ.get('M1_REALM_FILE') or os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', 'infrastructure', 'keycloak', 'dropwear-realm.json')
realm = json.load(open(REALM, encoding='utf-8'))


def form_post(url, data):
    req = urllib.request.Request(url, urllib.parse.urlencode(data).encode(), {'Content-Type': 'application/x-www-form-urlencoded'})
    return json.load(urllib.request.urlopen(req, timeout=20))['access_token']


def user_token(username):
    pw = [c['value'] for u in realm['users'] if u['username'] == username for c in u['credentials']][0]
    return form_post(KC, {'grant_type': 'password', 'client_id': 'dropwear-frontend', 'username': username, 'password': pw})


def service_token(client_id):
    secret = [c['secret'] for c in realm['clients'] if c['clientId'] == client_id][0]
    return form_post(KC, {'grant_type': 'client_credentials', 'client_id': client_id, 'client_secret': secret})


TOK = {'SUP': user_token('fournisseur1'), 'MER': user_token('marchand1'), 'ADM': user_token('admin1'),
       'SVC': service_token('order-service'), 'CLI': user_token('client1'), 'NONE': None}

spec = json.load(urllib.request.urlopen(BASE + '/v3/api-docs', timeout=20))
SCHEMAS = spec['components']['schemas']


def call(method, path, who, body=None, headers=None):
    h = {'Accept': 'application/json'}
    if TOK[who]:
        h['Authorization'] = 'Bearer ' + TOK[who]
    if body is not None:
        h['Content-Type'] = 'application/json'
    h.update(headers or {})
    data = body if isinstance(body, (bytes, type(None))) else (body if isinstance(body, str) else json.dumps(body)).encode()
    req = urllib.request.Request(BASE + path, data, h, method=method)
    try:
        r = urllib.request.urlopen(req, timeout=30)
        status, raw, hd = r.status, r.read(), dict(r.headers)
    except urllib.error.HTTPError as e:
        status, raw, hd = e.code, e.read(), dict(e.headers)
    try:
        parsed = json.loads(raw) if raw else None
    except ValueError:
        parsed = raw.decode(errors='replace')
    return status, parsed, hd


# ------------------------------------------------------------------ validation contre le schéma publié
TYPES = {'object': dict, 'array': list, 'string': str, 'integer': int, 'number': (int, float), 'boolean': bool}


def validate(v, sch, path, errs, extras):
    if '$ref' in sch:
        return validate(v, SCHEMAS[sch['$ref'].split('/')[-1]], path, errs, extras)
    if v is None:
        return                       # springdoc ne déclare pas « nullable » : un null n'est pas une erreur de contrat
    t = sch.get('type')
    if isinstance(t, list):
        t = next((x for x in t if x != 'null'), None)
    if t in TYPES:
        ok = isinstance(v, TYPES[t]) and not (t in ('integer', 'number') and isinstance(v, bool))
        if not ok:
            errs.append(f'{path}: attendu {t}, reçu {type(v).__name__}')
            return
    if 'enum' in sch and v not in sch['enum']:
        errs.append(f'{path}: {v!r} hors enum {sch["enum"]}')
    if isinstance(v, dict):
        for r in sch.get('required', []):
            if r not in v:
                errs.append(f'{path}: champ obligatoire absent « {r} »')
        props = sch.get('properties', {})
        for k, pv in v.items():
            if k in props:
                validate(pv, props[k], f'{path}.{k}', errs, extras)
            elif not sch.get('additionalProperties'):
                extras.add(f'{path}.{k}')
    if isinstance(v, list) and 'items' in sch:
        for i, it in enumerate(v[:3]):
            validate(it, sch['items'], f'{path}[{i}]', errs, extras)


rows, observed = [], {}


def documented(method, tpl):
    return spec['paths'].get(tpl, {}).get(method.lower())


def step(label, method, tpl, path, who, expect, body=None, headers=None, code=None, check=None):
    status, parsed, hd = call(method, path, who, body, headers)
    op = documented(method, tpl)
    docs = set(op['responses']) if op else set()
    notes = []
    ok = status == expect
    if not ok:
        notes.append(f'ATTENDU {expect}')
    if str(status) not in docs:
        notes.append('CODE NON DOCUMENTÉ')
    errs, extras = [], set()
    resp = (op or {}).get('responses', {}).get(str(status), {})
    content = resp.get('content', {})
    sch = next(iter(content.values()), {}).get('schema') if content else None
    if sch and parsed is not None:
        validate(parsed, sch, '$', errs, extras)
    elif sch is None and parsed not in (None, '') and status < 400 and content == {}:
        pass
    if errs:
        notes.append('SCHÉMA: ' + '; '.join(errs[:3]))
    if extras:
        notes.append('champs non documentés: ' + ', '.join(sorted(extras)[:4]))
    if code is not None:
        got = parsed.get('code') if isinstance(parsed, dict) else None
        if got != code:
            ok = False
            notes.append(f'code métier {got!r} ≠ {code!r}')
    if check:
        try:
            msg = check(parsed, hd)
            if msg:
                ok = False
                notes.append(msg)
        except Exception as e:  # noqa
            ok = False
            notes.append(f'vérification: {e!r}')
    bad = (not ok) or any(n.startswith(('CODE NON', 'SCHÉMA')) for n in notes)
    rows.append((('OK ' if not bad else 'KO '), method, tpl, label, status, '; '.join(notes)))
    observed.setdefault((method, tpl), set()).add(str(status))
    return parsed


RUN = str(int(time.time()))[-7:]
SKU = f'RUN-{RUN}-M'
SKU2 = f'RUN-{RUN}-L'
P = '/api/products'


def product_body(sku, **extra):
    b = {'name': f'Produit {RUN}', 'description': 'exécution complète de la documentation', 'brand': 'Dropwear',
         'category': 'HOODIE', 'variants': [{'sku': sku, 'attributes': {'size': 'M'}, 'wholesalePrice': 34.5,
                                              'initialStock': 100, 'lowStockThreshold': 10}]}
    b.update(extra)
    return b


# ================================================================== POST /api/products
T = '/api/products'
doc_example = spec['paths'][T]['post']['requestBody']['content']['application/json']['examples']['Hoodie avec une variante']['value']
if not isinstance(doc_example, str):
    doc_example = json.dumps(doc_example)
step('exemple Swagger tel quel (déjà publié par la session UI → conflit documenté, sinon 201)', 'POST', T, P, 'SUP',
     201 if call('GET', P + '/sku/HOOD-BOXY-BLK-M', 'SUP')[0] == 404 else 409, body=doc_example)
prod = step('SUPPLIER publie (supplierId pris du jeton)', 'POST', T, P, 'SUP', 201, body=product_body(SKU),
            check=lambda b, h: None if b['status'] == 'ACTIVE' and b['currency'] == 'TND' and b['variants'][0]['availableStock'] == 100 else 'stock/statut/devise inattendus')
PID = prod['id']
step('SKU déjà utilisé', 'POST', T, P, 'SUP', 409, body=product_body(SKU), code='SKU_ALREADY_EXISTS')
step('SKU en double dans la requête', 'POST', T, P, 'SUP', 400,
     body={**product_body('DUP-' + RUN), 'variants': product_body('DUP-' + RUN)['variants'] * 2}, code='DUPLICATE_SKU_IN_REQUEST')
step('corps vide → erreurs de validation', 'POST', T, P, 'SUP', 400, body={}, code='VALIDATION_ERROR',
     check=lambda b, h: None if b.get('errors') else 'champ errors absent')
step('prix négatif', 'POST', T, P, 'SUP', 400, body=product_body('NEG-' + RUN, variants=[{'sku': 'NEG-' + RUN, 'wholesalePrice': -1}]), code='VALIDATION_ERROR')
step('JSON illisible', 'POST', T, P, 'SUP', 400, body='{ceci n\'est pas du json', code='MALFORMED_REQUEST')
step('MERCHANT ne peut pas publier', 'POST', T, P, 'MER', 403, body=product_body('M-' + RUN), code='FORBIDDEN')
step('CLIENT (hors DropFlow) refusé', 'POST', T, P, 'CLI', 403, body=product_body('C-' + RUN))
step('sans jeton', 'POST', T, P, 'NONE', 401, body=product_body('N-' + RUN))
step('ADMIN sans supplierId', 'POST', T, P, 'ADM', 400, body=product_body('A1-' + RUN), code='SUPPLIER_ID_REQUIRED')
admin_prod = step('ADMIN publie pour un fournisseur', 'POST', T, P, 'ADM', 201, body=product_body('A2-' + RUN, supplierId='autre-fournisseur'))
step('SUPPLIER usurpe un autre supplierId', 'POST', T, P, 'SUP', 403, body=product_body('S2-' + RUN, supplierId='autre-fournisseur'), code='FORBIDDEN')
draft = step('brouillon (publish=false)', 'POST', T, P, 'SUP', 201, body=product_body('DRAFT-' + RUN, publish=False),
             check=lambda b, h: None if b['status'] == 'DRAFT' else 'statut ≠ DRAFT')

# ================================================================== GET /api/products
step('MERCHANT liste le catalogue', 'GET', T, P + '?size=5', 'MER', 200,
     check=lambda b, h: None if b['size'] == 5 and all(p['status'] == 'ACTIVE' for p in b['content']) else 'page/statut inattendus')
step('recherche texte q', 'GET', T, P + f'?q={SKU.lower()}', 'MER', 200,
     check=lambda b, h: None if b['totalElements'] == 1 and b['content'][0]['id'] == PID else f'attendu 1 résultat, reçu {b["totalElements"]}')
step('filtre prix + catégorie + inStock', 'GET', T, P + f'?q={RUN}&minPrice=30&maxPrice=40&category=hoodie&inStock=true', 'MER', 200,
     check=lambda b, h: None if b['totalElements'] >= 1 else 'aucun résultat')
step('prix hors fourchette', 'GET', T, P + f'?q={RUN}&minPrice=100', 'MER', 200,
     check=lambda b, h: None if b['totalElements'] == 0 else 'résultat inattendu')
step('MERCHANT ne reçoit pas le stock interne', 'GET', T, P + f'?q={SKU}', 'MER', 200,
     check=lambda b, h: None if 'physicalStock' not in b['content'][0]['variants'][0] else 'physicalStock exposé à un marchand !')
step('brouillon invisible au marchand', 'GET', T, P + f'?q=DRAFT-{RUN}', 'MER', 200, check=lambda b, h: None if b['totalElements'] == 0 else 'brouillon visible')
step('size=0', 'GET', T, P + '?size=0', 'MER', 400, code='INVALID_PAGINATION')
step('size=101', 'GET', T, P + '?size=101', 'MER', 400, code='INVALID_PAGINATION')
step('minPrice > maxPrice', 'GET', T, P + '?minPrice=50&maxPrice=10', 'MER', 400, code='INVALID_PRICE_RANGE')
step('MERCHANT demande status=DRAFT', 'GET', T, P + '?status=DRAFT', 'MER', 403, code='FORBIDDEN')
step('SUPPLIER voit ses brouillons', 'GET', T, P + f'?status=DRAFT&supplierId={draft["supplierId"]}&q=DRAFT-{RUN}', 'SUP', 200,
     check=lambda b, h: None if b['totalElements'] == 1 and 'physicalStock' in b['content'][0]['variants'][0] else 'brouillon/stock propriétaire manquant')
step('sans jeton', 'GET', T, P, 'NONE', 401)
step('CLIENT refusé', 'GET', T, P, 'CLI', 403)

# ================================================================== GET /api/products/{id} et /sku/{sku}
T = '/api/products/{id}'
step('MERCHANT lit la fiche', 'GET', T, f'{P}/{PID}', 'MER', 200, check=lambda b, h: None if 'reservedStock' not in b['variants'][0] else 'stock réservé exposé')
step('SUPPLIER propriétaire voit le stock interne', 'GET', T, f'{P}/{PID}', 'SUP', 200,
     check=lambda b, h: None if b['variants'][0]['physicalStock'] == 100 else 'physicalStock absent')
step('produit inconnu', 'GET', T, f'{P}/prd_inconnu', 'MER', 404, code='PRODUCT_NOT_FOUND')
step('brouillon invisible au marchand (404)', 'GET', T, f'{P}/{draft["id"]}', 'MER', 404, code='PRODUCT_NOT_FOUND')
step('sans jeton', 'GET', T, f'{P}/{PID}', 'NONE', 401)
T = '/api/products/sku/{sku}'
step('vérification de SKU (M2)', 'GET', T, f'{P}/sku/{SKU}', 'SVC', 200, check=lambda b, h: None if b['availableStock'] == 100 and b['sku'] == SKU else 'stock/sku inattendus')
step('SKU en minuscules', 'GET', T, f'{P}/sku/{SKU.lower()}', 'MER', 200)
step('SKU inconnu', 'GET', T, f'{P}/sku/NOPE-{RUN}', 'MER', 404, code='SKU_NOT_FOUND')

# ================================================================== PUT /{id} et PATCH /{id}/status
T = '/api/products/{id}'
step('SUPPLIER modifie sa fiche', 'PUT', T, f'{P}/{PID}', 'SUP', 200, body={'description': 'nouvelle description', 'brand': 'Autre'},
     check=lambda b, h: None if b['description'] == 'nouvelle description' and b['name'] == f'Produit {RUN}' else 'champs absents modifiés ou description inchangée')
step('nom vide', 'PUT', T, f'{P}/{PID}', 'SUP', 400, body={'name': ''}, code='VALIDATION_ERROR')
step('produit inconnu', 'PUT', T, f'{P}/prd_inconnu', 'SUP', 404, body={'brand': 'x'}, code='PRODUCT_NOT_FOUND')
step('MERCHANT refusé', 'PUT', T, f'{P}/{PID}', 'MER', 403, body={'brand': 'x'})
step('produit d\'un autre fournisseur', 'PUT', T, f'{P}/{admin_prod["id"]}', 'SUP', 403, body={'brand': 'x'})
T = '/api/products/{id}/status'
step('archiver', 'PATCH', T, f'{P}/{PID}/status', 'SUP', 200, body={'status': 'ARCHIVED'}, check=lambda b, h: None if b['status'] == 'ARCHIVED' else 'statut inchangé')
step('produit archivé invisible au marchand', 'GET', '/api/products/{id}', f'{P}/{PID}', 'MER', 404, code='PRODUCT_NOT_FOUND')
step('réserver un produit archivé', 'POST', '/api/products/{id}/reserve', f'{P}/{PID}/reserve', 'SVC', 409,
     body={'merchantId': 'm-x', 'variantSku': SKU, 'reservedQty': 1}, code='PRODUCT_NOT_ACTIVE')
step('republier', 'PATCH', T, f'{P}/{PID}/status', 'SUP', 200, body={'status': 'ACTIVE'})
step('statut invalide', 'PATCH', T, f'{P}/{PID}/status', 'SUP', 400, body={'status': 'NOPE'})
step('produit inconnu', 'PATCH', T, f'{P}/prd_inconnu/status', 'SUP', 404, body={'status': 'ACTIVE'}, code='PRODUCT_NOT_FOUND')

# ================================================================== variantes
T = '/api/products/{id}/variants'
step('ajouter une variante', 'POST', T, f'{P}/{PID}/variants', 'SUP', 201,
     body={'sku': SKU2, 'attributes': {'size': 'L'}, 'wholesalePrice': 36, 'initialStock': 5, 'lowStockThreshold': 2},
     check=lambda b, h: None if len(b['variants']) == 2 else 'variante non ajoutée')
step('SKU déjà utilisé', 'POST', T, f'{P}/{PID}/variants', 'SUP', 409, body={'sku': SKU2, 'wholesalePrice': 36}, code='SKU_ALREADY_EXISTS')
step('corps invalide', 'POST', T, f'{P}/{PID}/variants', 'SUP', 400, body={'sku': 'x'}, code='VALIDATION_ERROR')
step('produit inconnu', 'POST', T, f'{P}/prd_inconnu/variants', 'SUP', 404, body={'sku': 'ZZ-' + RUN, 'wholesalePrice': 1}, code='PRODUCT_NOT_FOUND')
T = '/api/products/{id}/variants/{sku}'
step('modifier prix et seuil', 'PUT', T, f'{P}/{PID}/variants/{SKU2}', 'SUP', 200, body={'wholesalePrice': 40, 'lowStockThreshold': 3},
     check=lambda b, h: None if any(v['sku'] == SKU2 and float(v['wholesalePrice']) == 40 and v['lowStockThreshold'] == 3 for v in b['variants']) else 'variante non modifiée')
step('SKU inconnu', 'PUT', T, f'{P}/{PID}/variants/NOPE-{RUN}', 'SUP', 404, body={'wholesalePrice': 1}, code='SKU_NOT_FOUND')
step('prix invalide', 'PUT', T, f'{P}/{PID}/variants/{SKU2}', 'SUP', 400, body={'wholesalePrice': -5}, code='VALIDATION_ERROR')

# ================================================================== réservations
T = '/api/products/{id}/reserve'
reserve_example = spec['paths'][T]['post']['requestBody']['content']['application/json']['examples']['Réservation 24 h']['value']
body_ex = json.loads(reserve_example) if isinstance(reserve_example, str) else reserve_example
body_ex['variantSku'] = SKU
res = step('exemple Swagger (MERCHANT, merchantId pris du jeton)', 'POST', T, f'{P}/{PID}/reserve', 'MER', 201, body=body_ex,
           check=lambda b, h: None if b['status'] == 'ACTIVE' and b['reservationId'].startswith('res_') and b['remainingQty'] == 10 else 'réservation inattendue')
RID = res['reservationId']
step('stock après réservation (propriétaire)', 'GET', '/api/products/{id}', f'{P}/{PID}', 'SUP', 200,
     check=lambda b, h: None if (b['variants'][0]['physicalStock'], b['variants'][0]['reservedStock'], b['variants'][0]['availableStock']) == (100, 10, 90) else f'stock {b["variants"][0]}')
key = {'Idempotency-Key': f'cle-{RUN}'}
r1 = step('Idempotency-Key : 1er appel', 'POST', T, f'{P}/{PID}/reserve', 'MER', 201, body={'variantSku': SKU, 'reservedQty': 5}, headers=key)
step('Idempotency-Key : rejeu → 200 + en-tête, même réservation', 'POST', T, f'{P}/{PID}/reserve', 'MER', 200, body={'variantSku': SKU, 'reservedQty': 5}, headers=key,
     check=lambda b, h: None if b['reservationId'] == r1['reservationId'] and h.get('Idempotent-Replay') == 'true' else 'rejeu non identique / en-tête absent')
step('stock demandé > disponible', 'POST', T, f'{P}/{PID}/reserve', 'MER', 409, body={'variantSku': SKU, 'reservedQty': 5000}, code='INSUFFICIENT_STOCK',
     check=lambda b, h: None if b.get('requestedQty') == 5000 and b.get('availableStock') == 85 else f'requestedQty/availableStock: {b.get("requestedQty")}/{b.get("availableStock")}')
step('quantité 0', 'POST', T, f'{P}/{PID}/reserve', 'MER', 400, body={'variantSku': SKU, 'reservedQty': 0}, code='VALIDATION_ERROR')
step('variantSku manquant', 'POST', T, f'{P}/{PID}/reserve', 'MER', 400, body={'reservedQty': 1}, code='VALIDATION_ERROR')
step('Idempotency-Key trop long', 'POST', T, f'{P}/{PID}/reserve', 'MER', 400, body={'variantSku': SKU, 'reservedQty': 1}, headers={'Idempotency-Key': 'k' * 200}, code='INVALID_IDEMPOTENCY_KEY')
step('SUPPLIER ne peut pas réserver', 'POST', T, f'{P}/{PID}/reserve', 'SUP', 403, body={'variantSku': SKU, 'reservedQty': 1}, code='FORBIDDEN')
step('merchantId usurpé', 'POST', T, f'{P}/{PID}/reserve', 'MER', 403, body={'merchantId': 'quelquun-d-autre', 'variantSku': SKU, 'reservedQty': 1}, code='FORBIDDEN')
step('ADMIN sans merchantId', 'POST', T, f'{P}/{PID}/reserve', 'ADM', 400, body={'variantSku': SKU, 'reservedQty': 1}, code='MERCHANT_ID_REQUIRED')
step('SERVICE réserve pour un marchand', 'POST', T, f'{P}/{PID}/reserve', 'SVC', 201, body={'merchantId': 'm-service', 'variantSku': SKU, 'reservedQty': 2, 'durationHours': 1})
step('produit inconnu', 'POST', T, f'{P}/prd_inconnu/reserve', 'MER', 404, body={'variantSku': SKU, 'reservedQty': 1}, code='PRODUCT_NOT_FOUND')
step('SKU inconnu', 'POST', T, f'{P}/{PID}/reserve', 'MER', 404, body={'variantSku': 'NOPE-' + RUN, 'reservedQty': 1}, code='SKU_NOT_FOUND')
step('sans jeton', 'POST', T, f'{P}/{PID}/reserve', 'NONE', 401, body={'variantSku': SKU, 'reservedQty': 1})

T = '/api/products/{id}/reservations/{reservationId}'
step('MERCHANT lit sa réservation', 'GET', T, f'{P}/{PID}/reservations/{RID}', 'MER', 200, check=lambda b, h: None if b['reservedQty'] == 10 else 'quantité inattendue')
step('SUPPLIER lit la réservation de son produit', 'GET', T, f'{P}/{PID}/reservations/{RID}', 'SUP', 200)
step('réservation inconnue', 'GET', T, f'{P}/{PID}/reservations/res_inconnue', 'MER', 404, code='RESERVATION_NOT_FOUND')
step('CLIENT refusé', 'GET', T, f'{P}/{PID}/reservations/{RID}', 'CLI', 403)

# ================================================================== déduction (SERVICE)
T = '/api/products/{id}/deduct'
ex = spec['paths'][T]['put']['requestBody']['content']['application/json']['examples']['Depuis le stock partagé']['value']
dbody = json.loads(ex) if isinstance(ex, str) else ex
dbody.update(variantSku=SKU, orderId='ORD-' + RUN)
step('exemple Swagger : stock partagé', 'PUT', T, f'{P}/{PID}/deduct', 'SVC', 200, body=dbody,
     check=lambda b, h: None if b['source'] == 'SHARED_STOCK' and b['duplicate'] is False and b['physicalStock'] == 97 else f'source/duplicate/stock: {b["source"]}/{b["duplicate"]}/{b["physicalStock"]}')
step('rejeu de la même commande → duplicate', 'PUT', T, f'{P}/{PID}/deduct', 'SVC', 200, body=dbody,
     check=lambda b, h: None if b['duplicate'] is True and b['physicalStock'] == 97 else 'le rejeu a déduit une seconde fois !')
step('même commande, autre quantité', 'PUT', T, f'{P}/{PID}/deduct', 'SVC', 409, body={**dbody, 'quantity': 4}, code='DEDUCTION_QUANTITY_MISMATCH')
step('quantité > stock', 'PUT', T, f'{P}/{PID}/deduct', 'SVC', 409, body={**dbody, 'orderId': 'ORD-BIG-' + RUN, 'quantity': 99999}, code='INSUFFICIENT_STOCK')
step('depuis une réservation', 'PUT', T, f'{P}/{PID}/deduct', 'ADM', 200, body={'orderId': 'ORD-R-' + RUN, 'variantSku': SKU, 'quantity': 4, 'reservationId': RID},
     check=lambda b, h: None if b['source'] == 'RESERVATION' and b['reservationId'] == RID else 'source inattendue')
step('corps invalide', 'PUT', T, f'{P}/{PID}/deduct', 'SVC', 400, body={'orderId': '', 'quantity': 0}, code='VALIDATION_ERROR')
step('produit inconnu', 'PUT', T, f'{P}/prd_inconnu/deduct', 'SVC', 404, body=dbody, code='PRODUCT_NOT_FOUND')
step('MERCHANT ne peut pas déduire', 'PUT', T, f'{P}/{PID}/deduct', 'MER', 403, body=dbody, code='FORBIDDEN')
step('SUPPLIER ne peut pas déduire', 'PUT', T, f'{P}/{PID}/deduct', 'SUP', 403, body=dbody)
step('réservation d\'un autre produit', 'PUT', T, f'{P}/{admin_prod["id"]}/deduct', 'ADM', 400, body={'orderId': 'ORD-X-' + RUN, 'variantSku': 'A2-' + RUN, 'quantity': 1, 'reservationId': RID}, code='RESERVATION_MISMATCH')

# ================================================================== annulation
T = '/api/products/{id}/reservations/{reservationId}'
step('MERCHANT annule (libère le reste)', 'DELETE', T, f'{P}/{PID}/reservations/{RID}', 'MER', 200,
     check=lambda b, h: None if b['status'] == 'CANCELLED' and b['releasedQty'] == 6 and b['consumedQty'] == 4 else f'état: {b["status"]} libéré={b["releasedQty"]} consommé={b["consumedQty"]}')
step('annuler deux fois (idempotent)', 'DELETE', T, f'{P}/{PID}/reservations/{RID}', 'MER', 200)
step('réservation inconnue', 'DELETE', T, f'{P}/{PID}/reservations/res_inconnue', 'MER', 404, code='RESERVATION_NOT_FOUND')
full = call('POST', f'{P}/{PID}/reserve', 'MER', {'variantSku': SKU, 'reservedQty': 3})[1]
call('PUT', f'{P}/{PID}/deduct', 'SVC', {'orderId': 'ORD-F-' + RUN, 'variantSku': SKU, 'quantity': 3, 'reservationId': full['reservationId']})
step('réservation entièrement consommée', 'DELETE', T, f'{P}/{PID}/reservations/{full["reservationId"]}', 'MER', 409, code='RESERVATION_CONSUMED')
step('MERCHANT ne peut pas annuler celle d\'un autre (SERVICE)', 'DELETE', T, f'{P}/{PID}/reservations/{[x for x in [call("POST", f"{P}/{PID}/reserve", "SVC", {"merchantId": "m-autre", "variantSku": SKU, "reservedQty": 1})[1]["reservationId"]]][0]}', 'MER', 403, code='FORBIDDEN')

# ================================================================== restock / stock / mouvements
T = '/api/products/{id}/restock'
step('réapprovisionner +50', 'PUT', T, f'{P}/{PID}/restock', 'SUP', 200, body={'variantSku': SKU, 'quantity': 50, 'referenceId': 'RET-' + RUN},
     check=lambda b, h: None if b['physicalStock'] == 100 - 3 - 4 - 3 + 50 else f'physicalStock={b["physicalStock"]}')
step('rejeu de la même référence : rien n\'est ajouté', 'PUT', T, f'{P}/{PID}/restock', 'SUP', 200, body={'variantSku': SKU, 'quantity': 50, 'referenceId': 'RET-' + RUN},
     check=lambda b, h: None if b['physicalStock'] == 100 - 3 - 4 - 3 + 50 else f'le rejeu a rajouté du stock ! {b["physicalStock"]}')
step('quantité 0', 'PUT', T, f'{P}/{PID}/restock', 'SUP', 400, body={'variantSku': SKU, 'quantity': 0}, code='VALIDATION_ERROR')
step('SKU inconnu', 'PUT', T, f'{P}/{PID}/restock', 'SUP', 404, body={'variantSku': 'NOPE-' + RUN, 'quantity': 1}, code='SKU_NOT_FOUND')
step('MERCHANT refusé', 'PUT', T, f'{P}/{PID}/restock', 'MER', 403, body={'variantSku': SKU, 'quantity': 1})
step('SERVICE réintègre (retour M6)', 'PUT', T, f'{P}/{PID}/restock', 'SVC', 200, body={'variantSku': SKU, 'quantity': 1, 'referenceId': 'M6-' + RUN})
T = '/api/products/{id}/stock'
st = call('GET', f'{P}/{PID}', 'SUP')[1]['variants'][0]
step('corriger le stock physique', 'PUT', T, f'{P}/{PID}/stock', 'SUP', 200, body={'variantSku': SKU, 'physicalStock': 200},
     check=lambda b, h: None if b['physicalStock'] == 200 and b['availableStock'] == 200 - b['reservedStock'] else f'stock {b}')
step('en dessous du réservé', 'PUT', T, f'{P}/{PID}/stock', 'SUP', 409, body={'variantSku': SKU, 'physicalStock': 0}, code='STOCK_BELOW_RESERVED')
step('SKU inconnu', 'PUT', T, f'{P}/{PID}/stock', 'SUP', 404, body={'variantSku': 'NOPE-' + RUN, 'physicalStock': 1}, code='SKU_NOT_FOUND')
step('SERVICE ne peut pas corriger', 'PUT', T, f'{P}/{PID}/stock', 'SVC', 403, body={'variantSku': SKU, 'physicalStock': 1})
T = '/api/products/{id}/movements'
step('journal (SUPPLIER)', 'GET', T, f'{P}/{PID}/movements?size=50', 'SUP', 200,
     check=lambda b, h: None if b['totalElements'] >= 8 else f'seulement {b["totalElements"]} mouvements')
step('journal filtré par SKU', 'GET', T, f'{P}/{PID}/movements?sku={SKU2}', 'SUP', 200)
step('MERCHANT refusé', 'GET', T, f'{P}/{PID}/movements', 'MER', 403)
step('produit inconnu', 'GET', T, f'{P}/prd_inconnu/movements', 'SUP', 404, code='PRODUCT_NOT_FOUND')


# ================================================================== balayage : 401 / 403 sur CHAQUE opération documentée
BODIES = {
    ('POST', '/api/products'): product_body('G-' + RUN),
    ('PUT', '/api/products/{id}'): {'brand': 'x'},
    ('PATCH', '/api/products/{id}/status'): {'status': 'ACTIVE'},
    ('POST', '/api/products/{id}/variants'): {'sku': 'G2-' + RUN, 'wholesalePrice': 1},
    ('PUT', '/api/products/{id}/variants/{sku}'): {'wholesalePrice': 1},
    ('POST', '/api/products/{id}/reserve'): {'variantSku': SKU, 'reservedQty': 1},
    ('PUT', '/api/products/{id}/deduct'): {'orderId': 'G-' + RUN, 'variantSku': SKU, 'quantity': 1},
    ('PUT', '/api/products/{id}/restock'): {'variantSku': SKU, 'quantity': 1},
    ('PUT', '/api/products/{id}/stock'): {'variantSku': SKU, 'physicalStock': 1},
}
for tpl, ops in sorted(spec['paths'].items()):
    for m in ops:
        concrete = tpl.replace('{id}', PID).replace('{sku}', SKU).replace('{reservationId}', RID)
        body = BODIES.get((m.upper(), tpl))
        step('balayage : sans jeton', m.upper(), tpl, concrete, 'NONE', 401, body=body)
        step('balayage : utilisateur sans rôle M1 (CLIENT)', m.upper(), tpl, concrete, 'CLI', 403, body=body)

# ================================================================== durcissement : entrées limites
T = '/api/products/{id}/movements'
step('movements : size=0', 'GET', T, f'{P}/{PID}/movements?size=0', 'SUP', 400, code='INVALID_PAGINATION')
step('movements : page=-1', 'GET', T, f'{P}/{PID}/movements?page=-1', 'SUP', 400, code='INVALID_PAGINATION')
step('movements : size=100000', 'GET', T, f'{P}/{PID}/movements?size=100000', 'SUP', 400, code='INVALID_PAGINATION')
T = '/api/products/{id}/stock'
step('stock : corps invalide', 'PUT', T, f'{P}/{PID}/stock', 'SUP', 400, body={'physicalStock': -1}, code='VALIDATION_ERROR')
step('stock : JSON illisible', 'PUT', T, f'{P}/{PID}/stock', 'SUP', 400, body='{oups', code='MALFORMED_REQUEST')
T = '/api/products/{id}/restock'
step('restock : JSON illisible', 'PUT', T, f'{P}/{PID}/restock', 'SUP', 400, body='{oups', code='MALFORMED_REQUEST')
T = '/api/products/{id}/variants/{sku}'
step('variante : JSON illisible', 'PUT', T, f'{P}/{PID}/variants/{SKU2}', 'SUP', 400, body='{oups', code='MALFORMED_REQUEST')
T = '/api/products'
step('liste : page=-1', 'GET', T, P + '?page=-1', 'MER', 400, code='INVALID_PAGINATION')
step('liste : status inconnu', 'GET', T, P + '?status=NOPE', 'SUP', 400)
step('liste : minPrice non numérique', 'GET', T, P + '?minPrice=abc', 'MER', 400)

# ------------------------------------------------------------------ rapport
ko = [r for r in rows if r[0] == 'KO ']
print(f'{len(rows)} scénarios exécutés, {len(rows) - len(ko)} conformes, {len(ko)} écarts\n')
for r in rows:
    print(f'{r[0]}{r[1]:6} {r[2]:50} {r[4]}  {r[3]}' + (f'   <-- {r[5]}' if r[5] else ''))
print('\n=== Couverture des codes documentés par opération ===')
total_doc = total_seen = 0
for tpl, ops in sorted(spec['paths'].items()):
    for m, op in ops.items():
        key = (m.upper(), tpl)
        docs = set(op['responses'])
        seen = observed.get(key, set())
        total_doc += len(docs)
        total_seen += len(docs & seen)
        missing = sorted(docs - seen)
        extra = sorted(seen - docs)
        print(f'{m.upper():6} {tpl:50} documentés={",".join(sorted(docs)):28} jamais obtenus={",".join(missing) or "-":10} non documentés obtenus={",".join(extra) or "-"}')
print(f'\ncodes documentés obtenus au moins une fois : {total_seen}/{total_doc}')
sys.exit(1 if ko else 0)
