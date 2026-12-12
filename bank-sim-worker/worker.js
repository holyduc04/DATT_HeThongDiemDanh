const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const amqp = require('amqplib');

const RABBITMQ_HOST = process.env.RABBITMQ_HOST || 'rabbitmq';
const RABBITMQ_PORT = process.env.RABBITMQ_PORT || '5672';
const RABBITMQ_USER = process.env.RABBITMQ_USER || 'attendance';
const RABBITMQ_PASS = process.env.RABBITMQ_PASS || 'attendance123';

const QUEUE_TRANSFER_REQUEST = process.env.BANK_QUEUE_TRANSFER_REQUEST || 'bank.transfer.request.q';
const QUEUE_RECONCILIATION_RESULT = process.env.BANK_QUEUE_RECONCILIATION_RESULT || 'bank.reconciliation.result.q';
const QUEUE_DLQ = process.env.BANK_QUEUE_DLQ || 'bank.reconciliation.dlq.q';

const PRIVATE_KEY_PATH = process.env.BANK_SIM_PRIVATE_KEY_PATH || '/private-keys/bank-private.pem';
const PUBLIC_KEY_PATH = process.env.BANK_SIM_PUBLIC_KEY_PATH || '/shared-keys/bank-public.pem';
const BATCH_DELAY_MS = Math.max(0, Number(process.env.BANK_SIM_BATCH_DELAY_MS || '60000'));
const DEFAULT_PROVIDER = process.env.BANK_SIM_PROVIDER || 'VIETINBANK';

function ensureRsaKeyPair() {
  fs.mkdirSync(path.dirname(PRIVATE_KEY_PATH), { recursive: true });
  fs.mkdirSync(path.dirname(PUBLIC_KEY_PATH), { recursive: true });

  if (fs.existsSync(PRIVATE_KEY_PATH) && fs.existsSync(PUBLIC_KEY_PATH)) {
    const privateKeyPem = fs.readFileSync(PRIVATE_KEY_PATH, 'utf8');
    const publicKeyPem = fs.readFileSync(PUBLIC_KEY_PATH, 'utf8');
    console.log(`[BANK-SIM] Loaded existing RSA-2048 keypair (${PUBLIC_KEY_PATH})`);
    return { privateKeyPem, publicKeyPem };
  }

  const { publicKey, privateKey } = crypto.generateKeyPairSync('rsa', {
    modulusLength: 2048,
    publicKeyEncoding: { type: 'spki', format: 'pem' },
    privateKeyEncoding: { type: 'pkcs8', format: 'pem' },
  });
  fs.writeFileSync(PRIVATE_KEY_PATH, privateKey, { encoding: 'utf8', mode: 0o600 });
  fs.writeFileSync(PUBLIC_KEY_PATH, publicKey, { encoding: 'utf8', mode: 0o644 });
  console.log(`[BANK-SIM] Generated new RSA-2048 keypair and published public key to ${PUBLIC_KEY_PATH}`);
  return { privateKeyPem: privateKey, publicKeyPem: publicKey };
}

function formatVietnamOffsetIso(date) {
  const vnMs = date.getTime() + 7 * 60 * 60 * 1000;
  const vn = new Date(vnMs);
  const pad = (n) => String(n).padStart(2, '0');
  const yyyy = vn.getUTCFullYear();
  const mm = pad(vn.getUTCMonth() + 1);
  const dd = pad(vn.getUTCDate());
  const hh = pad(vn.getUTCHours());
  const mi = pad(vn.getUTCMinutes());
  const ss = pad(vn.getUTCSeconds());
  return {
    iso: `${yyyy}-${mm}-${dd}T${hh}:${mi}:${ss}+07:00`,
    compactDate: `${yyyy}${mm}${dd}`,
  };
}

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

let connection = null;
let channel = null;
let shuttingDown = false;

async function start() {
  const { privateKeyPem, publicKeyPem } = ensureRsaKeyPair();
  const amqpUrl = `amqp://${encodeURIComponent(RABBITMQ_USER)}:${encodeURIComponent(RABBITMQ_PASS)}@${RABBITMQ_HOST}:${RABBITMQ_PORT}?heartbeat=60`;

  while (!shuttingDown) {
    try {
      connection = await amqp.connect(amqpUrl);
      connection.on('error', (err) => {
        console.error('[BANK-SIM] AMQP connection error:', err.message);
      });
      connection.on('close', () => {
        if (!shuttingDown) {
          console.warn('[BANK-SIM] AMQP connection closed, reconnecting in 3s...');
          setTimeout(start, 3000);
        }
      });

      channel = await connection.createChannel();
      await channel.assertQueue(QUEUE_DLQ, { durable: true });
      await channel.assertQueue(QUEUE_TRANSFER_REQUEST, {
        durable: true,
        arguments: {
          'x-dead-letter-exchange': '',
          'x-dead-letter-routing-key': QUEUE_DLQ,
        },
      });
      await channel.assertQueue(QUEUE_RECONCILIATION_RESULT, {
        durable: true,
        arguments: {
          'x-dead-letter-exchange': '',
          'x-dead-letter-routing-key': QUEUE_DLQ,
        },
      });
      await channel.prefetch(1);

      console.log(
        `[BANK-SIM] Ready. Listening on "${QUEUE_TRANSFER_REQUEST}" -> "${QUEUE_RECONCILIATION_RESULT}" (batch delay=${BATCH_DELAY_MS}ms)`
      );

      await channel.consume(QUEUE_TRANSFER_REQUEST, async (msg) => {
        if (!msg) return;
        const raw = msg.content.toString('utf8');
        let req;
        try {
          req = JSON.parse(raw);
          if (!req || !req.orderId || !req.orderCode || !req.orderPayloadHash || !Array.isArray(req.items)) {
            throw new Error('Missing mandatory fields in transfer batch request');
          }
        } catch (err) {
          console.error('[BANK-SIM] Invalid transfer request payload, sending to DLQ:', err.message);
          channel.nack(msg, false, false);
          return;
        }

        const provider = req.bankProvider || DEFAULT_PROVIDER;
        console.log(
          `[BANK-SIM] Accepted batch job #${req.jobId} for order ${req.orderCode} (${req.items.length} items). Simulating settlement in ${BATCH_DELAY_MS}ms...`
        );

        try {
          if (BATCH_DELAY_MS > 0) {
            await sleep(BATCH_DELAY_MS);
          }

          const { iso: occurredAt, compactDate } = formatVietnamOffsetIso(new Date());
          const signedItems = req.items.map((item, idx) => {
            const seq = String(idx + 1).padStart(4, '0');
            const payloadObj = {
              eventId: `EVT-${req.orderCode}-J${req.jobId || 0}-${seq}`,
              bankProvider: provider,
              orderCode: req.orderCode,
              orderPayloadHash: req.orderPayloadHash,
              itemId: item.itemId,
              amount: item.amount,
              currency: item.currency || 'VND',
              recipientAccountHash: item.recipientAccountHash,
              status: 'SUCCESS',
              bankTransactionId: `VTB-${compactDate}-${req.jobId || 0}-${seq}`,
              evidenceReference: `UNC-${req.orderCode}-${seq}`,
              failureReason: null,
              occurredAt,
            };
            const payload = JSON.stringify(payloadObj);
            const signature = crypto
              .sign('sha256', Buffer.from(payload, 'utf8'), privateKeyPem)
              .toString('base64');
            const ok = crypto.verify(
              'sha256',
              Buffer.from(payload, 'utf8'),
              publicKeyPem,
              Buffer.from(signature, 'base64')
            );
            if (!ok) {
              throw new Error(`RSA self-verification failed for item #${item.itemId}`);
            }
            return { payload, signature };
          });

          const resultBatch = {
            jobId: req.jobId,
            tenantId: req.tenantId || 1,
            orderId: req.orderId,
            orderCode: req.orderCode,
            bankProvider: provider,
            bankBatchTransactionId: `VTB-BATCH-${compactDate}-J${req.jobId || 0}`,
            settledAt: occurredAt,
            items: signedItems,
          };

          channel.sendToQueue(
            QUEUE_RECONCILIATION_RESULT,
            Buffer.from(JSON.stringify(resultBatch), 'utf8'),
            {
              persistent: true,
              contentType: 'application/json',
            }
          );
          channel.ack(msg);
          console.log(
            `[BANK-SIM] Settled batch job #${req.jobId} (${signedItems.length} signed results) -> "${QUEUE_RECONCILIATION_RESULT}"`
          );
        } catch (err) {
          console.error(`[BANK-SIM] Failed processing batch job #${req.jobId}, sending to DLQ:`, err.message);
          channel.nack(msg, false, false);
        }
      });
      return;
    } catch (err) {
      console.warn(`[BANK-SIM] Waiting for RabbitMQ (${err.message}); retrying in 3s...`);
      await sleep(3000);
    }
  }
}

async function shutdown() {
  shuttingDown = true;
  try {
    if (channel) await channel.close();
    if (connection) await connection.close();
  } catch {
    // ignore close errors during shutdown
  }
  process.exit(0);
}

process.on('SIGINT', shutdown);
process.on('SIGTERM', shutdown);

start();
