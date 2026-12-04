const express = require("express");
const fetch = require("node-fetch");
const router = express.Router();
const { askAI } = require("../services/ai");
const crypto = require("crypto");

// El servidor no guarda conversaciones: cada cliente envía su propio historial.
function cleanHistory(value) {
  if (!Array.isArray(value)) return [];
  return value
    .filter((m) => m && (m.role === "user" || m.role === "assistant") &&
      typeof m.content === "string" && m.content.trim())
    .slice(-10)
    .map((m) => ({ role: m.role, content: m.content.slice(0, 4000) }));
}

// Si DEKILLER_API_TOKEN está configurado, se exige en cada petición.
function requireToken(req, res, next) {
  const expected = (process.env.DEKILLER_API_TOKEN || "").trim();
  if (!expected) return next();
  const hash = (v) => crypto.createHash("sha256").update(v).digest();
  const received = req.get("authorization") || "";
  if (crypto.timingSafeEqual(hash(received), hash(`Bearer ${expected}`))) return next();
  return res.status(401).json({ error: "Token inválido o ausente." });
}

router.post("/", requireToken, async (req, res) => {
  try {
    const conversation = cleanHistory(req.body.history);
    const userMessage = req.body.message || "";
    const userImage = req.body.image;
    // Contexto enviado por la app Android. Se usa solo para esta respuesta
    // y no se guarda en el servidor.
    const memoryContext = typeof req.body.memoryContext === "string"
      ? req.body.memoryContext.slice(0, 6000)
      : "";

    if (!userMessage && !userImage) {
      return res.json({ reply: "⚠️ Escribe algo o envía una imagen." });
    }

    if (userMessage === "/reset") {
      return res.json({ reply: "🧠 El servidor ya no guarda memoria. Crea un chat nuevo para empezar de cero." });
    }

    if (userMessage === "/help") {
      return res.json({
        reply: `📌 Comandos:\n/help → ver ayuda\n💡 Novedad: Ahora puedes enviarme imágenes de tu pantalla.`
      });
    }

    const mensajeMinusculas = userMessage.toLowerCase();

    if (mensajeMinusculas.startsWith("abre ") || mensajeMinusculas.startsWith("abrir ")) {
      let app = mensajeMinusculas.replace("abre ", "").replace("abrir ", "").trim();
      let paquete = "";

      if (app.includes("youtube")) paquete = "com.google.android.youtube";
      else if (app.includes("whatsapp")) paquete = "com.whatsapp";
      else if (app.includes("facebook")) paquete = "com.facebook.katana";
      else if (app.includes("chrome")) paquete = "com.android.chrome";
      else if (app.includes("tiktok")) paquete = "com.zhiliaoapp.musically";

      if (paquete !== "") {
        const respuestaApp = `🚀 Ejecutando protocolo: Abriendo ${app}...`;
        return res.json({
          reply: respuestaApp,
          comando: "open_app",
          paquete: paquete
        });
      }
    }

    const pinterestMatch = (() => {
      const text = userMessage.trim();
      const intent = /^(?:por favor,?\s*)?(?:busca|buscar|encuentra|muestra|muéstrame|muestrame|dame|enséñame|enseñame|search|find)\s+/i;
      if (!intent.test(text)) return null;

      let query = text.replace(intent, "").trim();
      query = query.replace(/^en\s+pinterest\s+/i, "");
      query = query.replace(/\s+(?:de|en)\s+pinterest[.!?]*$/i, "");
      query = query.replace(/^(?:(?:una?|algunas?)\s+)?(?:imágenes?|imagenes?|fotos?|wallpapers?)\s+(?:de|sobre)\s+/i, "");
      query = query.replace(/^(?:una?|algunas?)\s+(?:imagen|foto)\s+(?:de|sobre)\s+/i, "");
      query = query.replace(/[.!?]+$/, "").trim();
      return query ? { 1: query } : null;
    })();

    if (pinterestMatch) {
      const query = pinterestMatch[1];
      try {
        const pinterestUrl = `http://127.0.0.1:${process.env.PORT || 3001}/pinterest/search?q=${encodeURIComponent(query)}`;
        const response = await fetch(pinterestUrl);
        const data = await response.json();

        if (!response.ok) throw new Error(data.error || "Pinterest search failed");

        const reply = data.results.length
          ? `🔎 Encontré ${data.results.length} resultados de Pinterest para: ${query}`
          : `🔎 No encontré Pins para: ${query}`;

        return res.json({ reply, pinterest: data });
      } catch (error) {
        console.error("Pinterest tool:", error);
        return res.status(502).json({
          reply: "❌ No pude buscar en Pinterest ahora mismo.",
          error: "pinterest_unavailable"
        });
      }
    }

    let messageContent;
    if (userImage) {
      messageContent = [
        { type: "text", text: userMessage || "Analiza esta imagen y descríbela." },
        { type: "image_url", image_url: { url: `data:image/jpeg;base64,${userImage}` } }
      ];
    } else {
      messageContent = userMessage;
    }

    conversation.push({ role: "user", content: messageContent });
    const reply = await askAI(conversation, memoryContext);

    res.json({ reply });
  } catch (error) {
    console.error(error);
    res.status(500).json({ error: "Error en chat" });
  }
});

module.exports = router;
