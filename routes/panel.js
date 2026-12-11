const express = require("express");
const crypto = require("crypto");
const router = express.Router();

// Panel (solo lectura): el bot de WhatsApp envía aquí una foto de su estado y la app la consulta.
// Igual que /chat, el servidor no guarda nada en disco: todo vive en memoria y se pierde al reiniciar.
// Si el servidor se reinicia, en la siguiente sincronización el bot vuelve a enviar su foto completa.
const ONLINE_MS = 90 * 1000;      // sin avisos en 90 s = desconectado
const MAX_BODY = 1000000;         // 1 MB por foto
const MAX_BOTS = 10;
const RATE_LIMIT = 300;           // peticiones por minuto y por IP
const BOT_ID = /^[a-z0-9_-]{1,32}$/i;

const bots = new Map(); // botId -> { meta, snapshot, receivedAt }
const hits = new Map();

const digest = (v) => crypto.createHash("sha256").update(String(v)).digest();
function tokenMatches(header, expected) {
  return crypto.timingSafeEqual(digest(header || ""), digest(`Bearer ${expected}`));
}

// Cada ruta exige su propio token: PANEL_BOT_TOKEN (el bot) o PANEL_APP_TOKEN (la app).
// También se aceptan los nombres viejos STELLAR_BOT_TOKEN / STELLAR_APP_TOKEN para no romper lo ya configurado.
function requireToken(envName) {
  return (req, res, next) => {
    const expected = (process.env[envName] || process.env[envName.replace("PANEL_", "STELLAR_")] || "").trim();
    if (!expected) return res.status(503).json({ error: "El panel no está configurado en el servidor." });
    if (!tokenMatches(req.get("authorization"), expected)) {
      return res.status(401).json({ error: "Token inválido o ausente." });
    }
    next();
  };
}

function rateLimit(req, res, next) {
  const now = Date.now();
  const key = req.ip;
  const entry = hits.get(key);
  if (!entry || now - entry.start > 60000) hits.set(key, { start: now, count: 1 });
  else if (++entry.count > RATE_LIMIT) return res.status(429).json({ error: "Demasiadas peticiones." });
  if (hits.size > 1000) hits.delete(hits.keys().next().value);
  next();
}
router.use(rateLimit);

const isOnline = (bot) => Date.now() - bot.receivedAt < ONLINE_MS;
const str = (v, n) => (typeof v === "string" ? v.slice(0, n) : "");

function validSnapshot(s) {
  return s && typeof s === "object" && s.schema === 1 && Array.isArray(s.groups) && s.groups.length <= 200
    && Array.isArray(s.audit) && s.audit.length <= 200 && s.totals && typeof s.totals === "object";
}

// ---- El bot ----
router.post("/bot/sync", requireToken("PANEL_BOT_TOKEN"), (req, res) => {
  const body = req.body || {};
  const id = body.botId;
  if (typeof id !== "string" || !BOT_ID.test(id)) return res.status(400).json({ error: "botId inválido." });
  if (!bots.has(id) && bots.size >= MAX_BOTS) return res.status(400).json({ error: "Demasiados bots." });

  const previous = bots.get(id);
  const meta = {
    name: str(body.name, 40), prefix: str(body.prefix, 5),
    connected: body.connected === true, startedAt: str(body.startedAt, 40)
  };

  if (body.snapshot !== undefined) {
    if (JSON.stringify(body.snapshot).length > MAX_BODY) return res.status(413).json({ error: "La foto es demasiado grande." });
    if (!validSnapshot(body.snapshot)) return res.status(400).json({ error: "Formato de foto no válido." });
    const { schema, groups, audit, totals } = body.snapshot;
    bots.set(id, { meta, snapshot: { schema, groups, audit, totals }, receivedAt: Date.now() });
  } else if (body.heartbeat === true && previous) {
    bots.set(id, { ...previous, meta, receivedAt: Date.now() });
  } else {
    // Aviso sin foto, pero el servidor no tiene ninguna (se reinició): pedirla
    bots.set(id, { meta, snapshot: previous?.snapshot || null, receivedAt: Date.now() });
    return res.json({ ok: true, needFull: true, commands: [] });
  }

  // "commands" queda reservado para la fase de edición; hoy siempre va vacío
  res.json({ ok: true, needFull: !bots.get(id).snapshot, commands: [] });
});

// ---- La app ----
router.get("/bots", requireToken("PANEL_APP_TOKEN"), (req, res) => {
  res.json([...bots].map(([id, b]) => ({
    id, name: b.meta.name, online: isOnline(b), connected: b.meta.connected && isOnline(b),
    lastSeen: new Date(b.receivedAt).toISOString(), totals: b.snapshot?.totals || null
  })));
});

function findBot(req, res) {
  const bot = bots.get(req.params.id);
  if (!bot) res.status(404).json({ error: "Bot desconocido." });
  return bot;
}

router.get("/bots/:id", requireToken("PANEL_APP_TOKEN"), (req, res) => {
  const bot = findBot(req, res);
  if (!bot) return;
  const groups = (bot.snapshot?.groups || []).map((g) => ({
    jid: g.jid, name: g.name, enabled: g.enabled,
    automod: g.settings?.automod === true, antilink: g.settings?.antilink === true,
    warnedPeople: g.warnings.length
  }));
  res.json({
    id: req.params.id, ...bot.meta, online: isOnline(bot), connected: bot.meta.connected && isOnline(bot),
    lastSeen: new Date(bot.receivedAt).toISOString(), totals: bot.snapshot?.totals || null, groups
  });
});

router.get("/bots/:id/groups/:jid", requireToken("PANEL_APP_TOKEN"), (req, res) => {
  const bot = findBot(req, res);
  if (!bot) return;
  const group = (bot.snapshot?.groups || []).find((g) => g.jid === req.params.jid);
  if (!group) return res.status(404).json({ error: "Grupo desconocido." });
  res.json(group);
});

router.get("/bots/:id/audit", requireToken("PANEL_APP_TOKEN"), (req, res) => {
  const bot = findBot(req, res);
  if (!bot) return;
  const limit = Math.min(Math.max(parseInt(req.query.limit, 10) || 50, 1), 200);
  const jid = typeof req.query.jid === "string" ? req.query.jid : null;
  res.json((bot.snapshot?.audit || []).filter((e) => !jid || e.jid === jid).slice(0, limit));
});

module.exports = router;
module.exports._state = { bots, hits };
