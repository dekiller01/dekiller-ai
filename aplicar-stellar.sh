#!/bin/sh
# Añade las 2 líneas de Stellar a server.js (si ya están, no hace nada)
set -e
cd "$(dirname "$0")"
if grep -q 'routes/stellar' server.js; then echo "server.js ya tiene Stellar"; exit 0; fi
sed -i 's#^const pinterestRoute = require("./routes/pinterest");#&\nconst stellarRoute = require("./routes/stellar");#' server.js
sed -i 's#^app.use("/pinterest", pinterestRoute);#&\napp.use("/stellar", stellarRoute);#' server.js
grep -n stellar server.js
