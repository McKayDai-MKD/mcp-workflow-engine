'use strict';

const amqp = require('amqplib');

const EXCHANGE = 'pulse.events';
const RABBITMQ_URI = process.env.RABBITMQ_URI || 'amqp://pulse:pulse_dev@localhost:5672';

/**
 * 发 instance.resume 消息到引擎（与 MCP PulseTrigger.resumeInstance 同构）。
 * @param {string} instanceId
 * @param {object} input  形如 { action: 'approve', note?: '...' }
 */
async function publishResume(instanceId, input) {
  const conn = await amqp.connect(RABBITMQ_URI);
  try {
    const ch = await conn.createChannel();
    await ch.assertExchange(EXCHANGE, 'topic', { durable: true });
    const body = JSON.stringify({ instanceId, input });
    ch.publish(EXCHANGE, 'instance.resume', Buffer.from(body));
    await ch.close();
  } finally {
    await conn.close();
  }
}

/**
 * 发一条合成的「手动发起」事件到引擎（与 lifecycle-hooks.ts 的 strapi.lifecycle 同构）。
 * 引擎消费端对 event_type 无感，只需 workflow 的 trigger_config.event === 'content.submit' 即可匹配。
 * @param {string} contentType  形如 'api::article.article'
 * @param {object} entity       触发时的实体（含 documentId）
 */
async function publishTrigger(contentType, entity) {
  const conn = await amqp.connect(RABBITMQ_URI);
  try {
    const ch = await conn.createChannel();
    await ch.assertExchange(EXCHANGE, 'topic', { durable: true });
    const payload = {
      event_type: 'content.submit',
      content_type: contentType,
      entity_id: entity.documentId || entity.id,
      entity,
      previous_entity: null,
      timestamp: new Date().toISOString(),
    };
    ch.publish(EXCHANGE, 'strapi.lifecycle', Buffer.from(JSON.stringify(payload)), { persistent: true });
    await ch.close();
  } finally {
    await conn.close();
  }
}

module.exports = { publishResume, publishTrigger };
