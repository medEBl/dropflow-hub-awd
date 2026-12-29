# Demo data

Fills an empty DropFlow with realistic examples: 17 products, 2 shops, 22 orders at every stage, parcels, payouts,
exchanges and support tickets. Everything goes through the API Gateway with the test accounts, so every business rule
applies and no database is touched directly.

From the repository root (Docker and Node 18+ required, nothing to install):

```
docker compose --profile all up -d --build
node Backend/demo-data/seed.mjs
```

The services need one or two minutes after `up`. If one is not ready, the script says which one and creates nothing: run
it again. It also creates nothing if the examples already exist.

At the end it prints the product reference to type during the demo: M1 generates a different one on every computer.

Product photos come from the Internet (`cdn.dummyjson.com`): without a connection, only the photos are missing.

To start again from empty databases (**deletes all local DropFlow data**): `docker compose --profile all down -v`, then the
two commands above.
