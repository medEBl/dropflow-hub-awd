package com.dropwear.m1.support;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

/**
 * MongoDB et RabbitMQ RÉELS (conteneurs Docker) partagés par toutes les classes de test d'intégration de la JVM :
 * démarrés une seule fois (singleton), arrêtés par Ryuk en fin de JVM.
 */
public final class TestInfrastructure {

    public static final String MONGO_IMAGE = "mongo:7.0";
    public static final String RABBIT_IMAGE = "rabbitmq:3.13-management";

    private static GenericContainer<?> mongo;
    private static RabbitMQContainer rabbit;

    private TestInfrastructure() {
    }

    public static synchronized void start() {
        if (mongo != null) {
            return;
        }
        GenericContainer<?> m = new GenericContainer<>(DockerImageName.parse(MONGO_IMAGE))
                .withExposedPorts(27017)
                .waitingFor(Wait.forLogMessage(".*[Ww]aiting for connections.*", 1));
        RabbitMQContainer r = new RabbitMQContainer(DockerImageName.parse(RABBIT_IMAGE));
        m.start();
        r.start();
        mongo = m;
        rabbit = r;
    }

    public static void register(DynamicPropertyRegistry registry) {
        start();
        registry.add("spring.data.mongodb.uri",
                () -> "mongodb://" + mongo.getHost() + ":" + mongo.getMappedPort(27017) + "/m1_test");
        registry.add("spring.rabbitmq.host", rabbit::getHost);
        registry.add("spring.rabbitmq.port", rabbit::getAmqpPort);
        registry.add("spring.rabbitmq.username", rabbit::getAdminUsername);
        registry.add("spring.rabbitmq.password", rabbit::getAdminPassword);
    }

    /** URL de l'API de gestion RabbitMQ (utilisée pour vérifier durabilité des files, arguments DLX, etc.). */
    public static String rabbitManagementUrl() {
        return "http://" + rabbit.getHost() + ":" + rabbit.getHttpPort();
    }

    public static String rabbitAdminUser() {
        return rabbit.getAdminUsername();
    }

    public static String rabbitAdminPassword() {
        return rabbit.getAdminPassword();
    }
}
