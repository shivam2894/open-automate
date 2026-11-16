import ws from 'k6/ws';
import { check, sleep } from 'k6';
import { Trend, Counter } from 'k6/metrics';
import { CONFIG } from './common/config.js';
import { authenticate } from './common/auth.js';

// Custom k6 metrics for STOMP performance & reliability
const stompDeliveryLatency = new Trend('ws_stomp_delivery_latency', true);
const stompMessagesReceived = new Counter('stomp_messages_received');
const stompReceiptsReceived = new Counter('stomp_receipts_received');
const stompErrorsReceived = new Counter('stomp_errors_received');

export const options = {
  stages: [
    { duration: '1m', target: 10 },  // Warm-up 10 WS clients
    { duration: '2m', target: 50 },  // Ramp to 50 clients
    { duration: '5m', target: 50 },  // Hold 50 clients
    { duration: '1m', target: 0 },   // Disconnect
  ],
  thresholds: {
    'ws_connecting': ['p(95)<1000'],
    'ws_stomp_delivery_latency': ['p(95)<250'],
    'stomp_errors_received': ['count<5'],
  },
  insecureSkipTLSVerify: CONFIG.insecureSkipTLSVerify,
};

export function setup() {
  const session = authenticate();
  return { session };
}

function parseStompFrame(raw) {
  if (!raw || typeof raw !== 'string') return null;
  const cleaned = raw.endsWith('\0') ? raw.slice(0, -1) : raw;
  const headerBodySplit = cleaned.indexOf('\n\n');
  if (headerBodySplit === -1) {
    const lines = cleaned.split('\n');
    return { command: lines[0].trim(), headers: {}, body: '' };
  }
  const headerPart = cleaned.substring(0, headerBodySplit);
  const body = cleaned.substring(headerBodySplit + 2);
  const lines = headerPart.split('\n');
  const command = lines[0].trim();
  const headers = {};
  for (let i = 1; i < lines.length; i++) {
    const colonIdx = lines[i].indexOf(':');
    if (colonIdx > 0) {
      const k = lines[i].substring(0, colonIdx).trim().toLowerCase();
      const v = lines[i].substring(colonIdx + 1).trim();
      headers[k] = v;
    }
  }
  return { command, headers, body };
}

export default function (data) {
  const authHeaders = data.session.headers;
  // Convert http/https to ws/wss and use verified endpoint /ws/executions/websocket
  const wsBase = CONFIG.baseUrl.replace('https://', 'wss://').replace('http://', 'ws://');
  const wsUrl = `${wsBase}/ws/executions/websocket`;
  // Authoritative destination published by ExecutionPubSubBridge and ActiveExecutionHeartbeatSweeper
  const executionId = CONFIG.executionId;
  const targetDestination = `/topic/executions/${executionId}`;

  const params = {
    headers: authHeaders,
    insecureSkipTLSVerify: CONFIG.insecureSkipTLSVerify,
    tags: { name: 'StompWebSocketFanout' },
  };

  const response = ws.connect(wsUrl, params, function (socket) {
    socket.on('open', () => {
      // 1. Send STOMP CONNECT frame
      const connectFrame = 'CONNECT\naccept-version:1.2,1.1,1.0\nheart-beat:10000,10000\n\n\0';
      socket.send(connectFrame);
    });

    socket.on('message', (msg) => {
      const frame = parseStompFrame(msg);
      if (!frame) return;

      if (frame.command === 'CONNECTED') {
        // 2. Send STOMP SUBSCRIBE frame to authoritative execution topic with receipt barrier
        const subId = `sub-${__VU}-${__ITER}`;
        const receiptId = `sub-rcpt-${subId}`;
        const subFrame = `SUBSCRIBE\nid:${subId}\ndestination:${targetDestination}\nreceipt:${receiptId}\n\n\0`;
        socket.send(subFrame);
      } else if (frame.command === 'RECEIPT') {
        stompReceiptsReceived.add(1);
        const receiptId = frame.headers['receipt-id'];
        if (receiptId && receiptId.startsWith('disc-')) {
          // Graceful close upon receiving DISCONNECT receipt confirmation
          socket.close();
        }
      } else if (frame.command === 'MESSAGE') {
        stompMessagesReceived.add(1);
        // Execution ID correlation verification
        const msgDestination = frame.headers['destination'];
        if (msgDestination && msgDestination === targetDestination) {
          try {
            if (frame.body) {
              const payload = JSON.parse(frame.body);
              const ts = payload.timestamp || payload.sentAt || payload.time;
              if (ts) {
                const sentTime = typeof ts === 'number' ? ts : Date.parse(ts);
                if (!isNaN(sentTime) && sentTime > 0) {
                  const latency = Date.now() - sentTime;
                  if (latency >= 0 && latency < 60000) {
                    stompDeliveryLatency.add(latency);
                  }
                }
              }
            }
          } catch (e) {
            // Payload not JSON or missing timestamp, message reception still accounted
          }
        }
      } else if (frame.command === 'ERROR') {
        stompErrorsReceived.add(1);
      }
    });

    socket.on('error', (e) => {
      stompErrorsReceived.add(1);
    });

    // Hold the connection open for 30 seconds per iteration, then gracefully disconnect with RECEIPT
    socket.setTimeout(() => {
      try {
        const discReceipt = `disc-${__VU}-${__ITER}`;
        const disconnectFrame = `DISCONNECT\nreceipt:${discReceipt}\n\n\0`;
        socket.send(disconnectFrame);
      } catch (err) {
        socket.close();
      }
      // Safety timeout to ensure socket closes even if server RECEIPT frame is delayed
      socket.setTimeout(() => {
        socket.close();
      }, 1000);
    }, 30000);
  });

  check(response, {
    'WebSocket connection established successfully': (r) => r && r.status === 101,
  });

  sleep(1);
}
