#!/bin/bash
# Starts a Nightscout with an empty database on port 1337 of this machine and writes an access token for it to ns-token.txt.
# The secret and the token exist only on this runner. For the review only, drop it before a merge.
set -e
SECRET=$(openssl rand -hex 12)
docker network create ns
docker run -d --name mongo --network ns mongo:5
docker run -d --name nightscout --network ns -p 1337:1337 -e MONGODB_URI=mongodb://mongo:27017/ns -e API_SECRET="$SECRET" \
  -e INSECURE_USE_HTTP=true -e AUTH_DEFAULT_ROLES=denied -e DISPLAY_UNITS=mmol -e HOSTNAME=0.0.0.0 -e PORT=1337 \
  -e ENABLE="careportal iob cob pump openaps loop" nightscout/cgm-remote-monitor:latest
HASH=$(printf %s "$SECRET" | sha1sum | cut -d' ' -f1)
for i in $(seq 1 90); do curl -sf -H "api-secret: $HASH" http://localhost:1337/api/v1/status.json > status.json && break; sleep 2; done
head -c 200 status.json; echo
curl -sf -X POST -H "api-secret: $HASH" -H "Content-Type: application/json" -d '{"name":"aaps","roles":["admin"],"notes":"test"}' \
  http://localhost:1337/api/v2/authorization/subjects > /dev/null
curl -sf -H "api-secret: $HASH" http://localhost:1337/api/v2/authorization/subjects | jq -r '.[] | select(.name == "aaps") | .accessToken' > ns-token.txt
[ "$(wc -c < ns-token.txt)" -gt 10 ] && echo "Nightscout is ready"
