import assert from "node:assert/strict";
import { test } from "node:test";
import { can, INCIDENTS, logistics, M4Error, nextAction, PIPELINE, SESSION_EXPIRED } from "../lib/m4";

test("M4 : chaque étape a une seule action suivante, les états finaux aucune", () => {
  assert.deepEqual(PIPELINE.map(nextAction), ["collect", "pack", "ship", "deliver", null]);
  assert.deepEqual(INCIDENTS.map(nextAction), [null, null]);
});

test("M4 : mêmes rôles que l'API", () => {
  for (const role of ["LOGISTICS", "ADMIN"]) assert.equal(can.act([role]), true);
  for (const role of ["AGENT", "SUPPORT", "FINANCE_AGENT", "MERCHANT"]) {
    assert.equal(can.read([role]), true);
    assert.equal(can.act([role]), false);
  }
  assert.equal(can.read(["SUPPLIER"]), false);
  assert.equal(can.allMerchants(["MERCHANT"]), false);
});

test("M4 : redirection vers /login, 401 et 409 donnent un message clair", async (t) => {
  const reply = (response: Partial<Response>) =>
    t.mock.method(globalThis, "fetch", async () => ({ ok: false, redirected: false, text: async () => "", ...response }) as Response);

  reply({ ok: true, status: 200, redirected: true });
  await assert.rejects(logistics.parcels(), (e: M4Error) => e.status === 401 && e.message === SESSION_EXPIRED);
  reply({ status: 401 });
  await assert.rejects(logistics.parcels(), (e: M4Error) => e.status === 401);
  reply({ status: 409, text: async () => '{"detail":"Cannot ship parcel 3"}' });
  await assert.rejects(logistics.ship(3), (e: M4Error) => e.status === 409 && /statut du colis a changé/.test(e.message));
});
