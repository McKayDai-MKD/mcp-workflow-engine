import amqp, { type Channel, type ChannelModel } from "amqplib";

let conn: ChannelModel | null = null;
let channel: Channel | null = null;

const EXCHANGE = "pulse.events";
const QUEUE_INSTANCE_START = "pulse.instance.start";

async function getRabbitMQChannel(): Promise<Channel> {
  if (channel) return channel;

  const host = process.env.RABBITMQ_HOST || "localhost";
  const port = parseInt(process.env.RABBITMQ_PORT || "5672", 10);
  const user = process.env.RABBITMQ_USER || "pulse";
  const password = process.env.RABBITMQ_PASSWORD || "pulse_dev";

  const url = `amqp://${user}:${password}@${host}:${port}`;

  conn = await amqp.connect(url);
  conn.on("error", (err: Error) => {
    console.error("[pulse] RabbitMQ connection error:", err.message);
    channel = null;
    conn = null;
  });
  conn.on("close", () => {
    console.warn("[pulse] RabbitMQ connection closed, will reconnect on next publish");
    channel = null;
    conn = null;
  });

  channel = await conn.createChannel();
  await channel.assertExchange(EXCHANGE, "topic", { durable: true });
  await channel.assertQueue(QUEUE_INSTANCE_START, { durable: true });
  await channel.bindQueue(QUEUE_INSTANCE_START, EXCHANGE, "instance.start");

  console.log("[pulse] RabbitMQ connected, exchange and queue ready");
  return channel;
}

async function publishEvent(routingKey: string, payload: Record<string, any>): Promise<void> {
  try {
    const ch = await getRabbitMQChannel();
    const message = Buffer.from(JSON.stringify({
      ...payload,
      timestamp: new Date().toISOString(),
    }));
    ch.publish(EXCHANGE, routingKey, message, { persistent: true });
    console.log(`[pulse] Event published: ${routingKey}`, payload);
  } catch (err) {
    console.error("[pulse] Failed to publish event:", err);
  }
}

export async function publishStrapiEvent(
  eventType: string,
  contentType: string,
  entity: Record<string, any>,
  previousEntity: Record<string, any> | null
): Promise<void> {
  const payload = {
    event_type: eventType,
    content_type: contentType,
    entity_id: entity.id || entity.documentId,
    entity,
    previous_entity: previousEntity,
  };

  await publishEvent("strapi.lifecycle", payload);
}

export default {
  async bootstrap({ strapi }: { strapi: any }) {
    console.log("[pulse] Lifecycle hooks bootstrap started");

    try {
      await getRabbitMQChannel();
    } catch (err) {
      console.error("[pulse] Failed to connect to RabbitMQ on bootstrap:", err);
    }

    const contentTypes = strapi.contentTypes;
    for (const [uid, ct] of Object.entries(contentTypes)) {
      const contentType = ct as any;
      if (uid.startsWith("admin::") || uid.startsWith("plugin::")) continue;
      if (contentType.uid && contentType.uid.startsWith("api::")) {
        strapi.db.lifecycles.subscribe({
          models: [contentType.uid],

          async afterCreate(event: any) {
            await publishStrapiEvent(
              `${contentType.info.singularName}.created`,
              contentType.uid,
              event.result,
              null
            );
          },

          async afterUpdate(event: any) {
            await publishStrapiEvent(
              `${contentType.info.singularName}.updated`,
              contentType.uid,
              event.result,
              event.params?.data ? { ...event.result, ...event.params.data } : event.result
            );
          },

          async afterDelete(event: any) {
            await publishStrapiEvent(
              `${contentType.info.singularName}.deleted`,
              contentType.uid,
              event.result,
              null
            );
          },
        });
      }
    }

    console.log("[pulse] Lifecycle hooks registered for all Content-Types");
  },
};
