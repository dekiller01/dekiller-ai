#!/bin/sh
# Deja server.js con el panel en /panel (y la ruta vieja /stellar como alias). Si ya está hecho, no cambia nada.
set -e
cd "$(dirname "$0")"
if grep -q 'routes/panel' server.js; then echo "server.js ya tiene el panel"; grep -n -i "panel\|stellar" server.js; exit 0; fi
# quita las líneas del nombre viejo, si existen
sed -i '/routes\/stellar/d; /app.use("\/stellar"/d' server.js
sed -i 's#^const pinterestRoute = require("./routes/pinterest");#&\nconst panelRoute = require("./routes/panel");#' server.js
sed -i 's#^app.use("/pinterest", pinterestRoute);#&\napp.use("/panel", panelRoute);\napp.use("/stellar", panelRoute); // alias antiguo#' server.js
grep -n -i "panel\|stellar" server.js
