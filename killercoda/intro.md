# DropFlow Hub dans le cloud

Cliquer sur la commande : elle télécharge le projet et le démarre.

```
git clone -q --depth 1 -b develop https://github.com/medEBl/dropflow-hub-awd.git && bash dropflow-hub-awd/Backend/cloud/start.sh
```{{exec}}

Quand le terminal affiche **DropFlow est en ligne**, ouvrir :

- [le site]({{TRAFFIC_HOST1_3000}})
- [l'API des 7 microservices]({{TRAFFIC_HOST1_8080}}/swagger-ui.html)
- [Eureka]({{TRAFFIC_HOST1_8761}})

Comptes de test, mot de passe = nom : `admin1`, `merchant1`, `agent1`, `logistic1`, `finance1`, `support1`, `supplier1`.

> La machine est effacée au bout d'une heure.
