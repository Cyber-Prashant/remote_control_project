// 🔒 UPGRADED Remote Control C2 Server
// Features: Persistent Tokens, API Security, Remote Password Setting, Enhanced Logging

const express = require('express');
const cors = require('cors');
const bodyParser = require('body-parser');
const fs = require('fs');
const path = require('path');
const app = express();

// SECURITY CONFIG
let ADMIN_API_KEY = 'secret-admin-key-123';
const DEVICE_API_KEY = 'device-auth-key-456';

// Middleware
app.use(cors());
app.use(bodyParser.json());

// Persistent Storage
const DATA_FILE = path.join(__dirname, 'db.json');
let db = {
  devices: {}, // deviceId -> { name, token, os, lastSeen, status }
  commands: {}, // commandId -> { deviceId, action, status, result }
  logs: [],
  config: {
    adminKey: 'secret-admin-key-123'
  }
};

// Load existing data
if (fs.existsSync(DATA_FILE)) {
  try {
    db = JSON.parse(fs.readFileSync(DATA_FILE));
    // Ensure config exists for older DB versions
    if (!db.config) db.config = { adminKey: 'secret-admin-key-123' };
    ADMIN_API_KEY = db.config.adminKey;
  } catch (e) {
    console.error("Error loading DB, starting fresh");
  }
}

function saveDB() {
  db.config.adminKey = ADMIN_API_KEY;
  fs.writeFileSync(DATA_FILE, JSON.stringify(db, null, 2));
}

// ===== HELPER FUNCTIONS =====
function logAction(deviceId, action, details) {
  const log = {
    timestamp: new Date().toISOString(),
    deviceId,
    action,
    details
  };
  db.logs.push(log);
  if (db.logs.length > 500) db.logs.shift(); // Keep last 500
  console.log(`[${log.timestamp}] [${deviceId}] ${action}`);
  saveDB();
}

// Auth Middleware
const authDevice = (req, res, next) => {
  const key = req.headers['x-device-key'];
  if (key !== DEVICE_API_KEY) return res.status(401).json({ error: 'Unauthorized Device' });
  next();
};

const authAdmin = (req, res, next) => {
  const key = req.headers['x-admin-key'];
  if (key !== ADMIN_API_KEY) return res.status(401).json({ error: 'Unauthorized Admin' });
  next();
};

// 0️⃣ UPDATE ADMIN KEY (From Device)
app.post('/api/set-admin-key', authDevice, (req, res) => {
  const { newAdminKey } = req.body;
  if (!newAdminKey) return res.status(400).json({ error: 'Key required' });

  ADMIN_API_KEY = newAdminKey;
  logAction('SYSTEM', 'ADMIN_KEY_UPDATED', { message: 'Admin key was changed via device' });
  res.json({ success: true, message: 'Admin key updated on server' });
});

// 1️⃣ DEVICE REGISTRATION (With Permanent Token)
app.post('/api/register', authDevice, (req, res) => {
  const { deviceId, deviceName, osVersion } = req.body;

  if (!db.devices[deviceId]) {
    const permanentToken = 'TOKEN_' + Math.random().toString(36).substring(2, 15);
    db.devices[deviceId] = {
      deviceId,
      deviceName,
      osVersion,
      permanentToken,
      registeredAt: new Date().toISOString(),
      status: 'online'
    };
    logAction(deviceId, 'NEW_REGISTRATION', { deviceName });
  }

  db.devices[deviceId].lastSeen = new Date().toISOString();
  db.devices[deviceId].status = 'online';
  saveDB();

  res.json({
    success: true,
    token: db.devices[deviceId].permanentToken
  });
});

// 2️⃣ COMMAND POLLING
app.get('/api/device/:deviceId/commands', authDevice, (req, res) => {
  const { deviceId } = req.params;
  const device = db.devices[deviceId];

  if (!device) return res.status(404).json({ error: 'Not Found' });
  device.lastSeen = new Date().toISOString();
  device.status = 'online';

  // Find pending commands for this device
  const pendingCmdId = Object.keys(db.commands).find(id =>
    db.commands[id].deviceId === deviceId && db.commands[id].status === 'pending'
  );

  if (pendingCmdId) {
    const cmd = db.commands[pendingCmdId];
    res.json({ id: pendingCmdId, ...cmd });
    // Note: status is updated when device reports back
  } else {
    res.json({ status: 'no_commands' });
  }
});

// 3️⃣ QUEUE COMMAND (Admin)
app.post('/api/device/:deviceId/command', authAdmin, (req, res) => {
  const { deviceId } = req.params;
  const { action, packageName, newPassword } = req.body;

  if (!db.devices[deviceId]) return res.status(404).json({ error: 'Device unknown' });

  const commandId = 'CMD_' + Date.now();
  db.commands[commandId] = {
    deviceId,
    action,
    packageName,
    newPassword,
    status: 'pending',
    createdAt: new Date().toISOString()
  };

  logAction(deviceId, 'COMMAND_QUEUED', { action, commandId });
  saveDB();
  res.json({ success: true, commandId });
});

// 4️⃣ REPORT RESULT
app.post('/api/device/:deviceId/command/:commandId/result', authDevice, (req, res) => {
  const { commandId } = req.params;
  const { status, message, data, error } = req.body;

  if (db.commands[commandId]) {
    db.commands[commandId].status = status;
    db.commands[commandId].result = { message, data, error, completedAt: new Date().toISOString() };
    logAction(db.commands[commandId].deviceId, 'COMMAND_FINISHED', { commandId, status });
    saveDB();
  }
  res.json({ success: true });
});

// 5️⃣ DASHBOARD DATA (Admin)
app.get('/api/devices', authAdmin, (req, res) => {
  res.json({ devices: Object.values(db.devices) });
});

app.get('/api/logs', authAdmin, (req, res) => {
  res.json({ logs: db.logs.slice(-100).reverse() });
});

app.get('/api/command/:commandId/status', authAdmin, (req, res) => {
  res.json(db.commands[req.params.commandId] || { error: 'Not found' });
});

// EVENT LOGGING (New feature: device reports local happenings)
app.post('/api/device/:deviceId/event', authDevice, (req, res) => {
  const { event, details } = req.body;
  logAction(req.params.deviceId, 'DEVICE_EVENT', { event, ...details });
  res.json({ success: true });
});

app.use(express.static('public'));

const PORT = process.env.PORT || 3000;
const PUBLIC_URL = 'https://unethnologic-superzealously-giavanna.ngrok-free.dev';

app.listen(PORT, () => {
  console.log(`
╔════════════════════════════════════════════════════════════════╗
║   🛡️  SECURE REMOTE CONTROL C2 SERVER STARTED                  ║
╠════════════════════════════════════════════════════════════════╣
║   📍 Local Access:     http://localhost:${PORT}                ║
║   🌐 Remote Access:    ${PUBLIC_URL}                           ║
║                                                                ║
║   🔑 Admin Key:        ${ADMIN_API_KEY} (Generate in App)      ║
║   🔑 Device Auth Key:  ${DEVICE_API_KEY}                           ║
╚════════════════════════════════════════════════════════════════╝
  `);
});
