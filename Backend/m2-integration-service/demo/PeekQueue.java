import java.nio.charset.StandardCharsets;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.GetResponse;

/**
 * Affiche les messages d'une file RabbitMQ SANS les consommer (ils sont remis dans la file à la fermeture).
 * Utile sans la console web (broker de développement). Lancé par peek-queue.sh.
 */
public class PeekQueue {

    public static void main(String[] args) throws Exception {
        String queue = args.length > 0 ? args[0] : "m3.orders.imported";
        int max = args.length > 1 ? Integer.parseInt(args[1]) : 10;

        ConnectionFactory factory = new ConnectionFactory();
        factory.setHost(System.getProperty("rabbit.host", "localhost"));
        factory.setUsername(System.getProperty("rabbit.user", "dropflow"));
        factory.setPassword(System.getProperty("rabbit.password", "dropflow"));
        try (Connection connection = factory.newConnection(); Channel channel = connection.createChannel()) {
            long count = channel.messageCount(queue);
            System.out.println("File " + queue + " : " + count + " message(s)");
            for (int i = 0; i < Math.min(count, max); i++) {
                GetResponse response = channel.basicGet(queue, false);   // pas d'ack : le message reste dans la file
                if (response == null) {
                    break;
                }
                System.out.println("--- " + response.getProps().getType() + " (routing key " + response.getEnvelope().getRoutingKey() + ")");
                System.out.println(new String(response.getBody(), StandardCharsets.UTF_8));
            }
        }
    }
}
