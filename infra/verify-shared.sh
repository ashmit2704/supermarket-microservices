#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.."
work_dir=$(mktemp -d)
suffix=$(openssl rand -hex 6)
postgres="supermarket-shared-db-$suffix"
keycloak="supermarket-shared-oidc-$suffix"
pids=()
cleanup() {
  status=$?
  if (( status != 0 )); then
    for log in "$work_dir"/*.log; do
      [[ ! -f "$log" ]] || tail -n 40 "$log"
    done
  fi
  for pid in "${pids[@]}"; do
    kill -- "-$pid" 2>/dev/null || true
  done
  wait || true
  docker rm -fv "$keycloak" "$postgres" >/dev/null 2>&1 || true
  rm -f "$work_dir"/{realm.json,cert.pem,key.pem,api-gateway.log,product-service.log,inventory-service.log,cart-billing-service.log}
  rmdir "$work_dir"
}
trap cleanup EXIT

export OIDC_CLIENT_ID=supermarket OIDC_ADMIN_GROUP=store-admins
OIDC_CLIENT_SECRET=$(openssl rand -hex 24)
SHARED_TEST_ADMIN_PASSWORD=$(openssl rand -hex 24)
SHARED_TEST_SHOPPER_PASSWORD=$(openssl rand -hex 24)
INVENTORY_OPERATION_TOKEN=$(openssl rand -hex 32)
export OIDC_CLIENT_SECRET SHARED_TEST_ADMIN_PASSWORD SHARED_TEST_SHOPPER_PASSWORD INVENTORY_OPERATION_TOKEN
export OIDC_ISSUER_URI=http://127.0.0.1:8180/realms/supermarket
export SHARED_TEST_ORIGIN=https://127.0.0.1:8443
export SHARED_TEST_TLS_DIR="$work_dir"
export POSTGRES_USER=supermarket_fixture
POSTGRES_PASSWORD=$(openssl rand -hex 24)
export POSTGRES_PASSWORD

node --input-type=module >"$work_dir/realm.json" <<'JS'
const env = process.env;
function user(username, password, groups) {
  return {
    username, enabled: true, firstName: 'Test', lastName: 'Account',
    email: `${username}@example.test`, emailVerified: true, groups,
    credentials: [{ type: 'password', value: password, temporary: false }],
  };
}

console.log(JSON.stringify({
  realm: 'supermarket',
  enabled: true,
  sslRequired: 'none',
  groups: [{ name: env.OIDC_ADMIN_GROUP }],
  users: [
    user('store-admin', env.SHARED_TEST_ADMIN_PASSWORD, ['/' + env.OIDC_ADMIN_GROUP]),
    user('shopper', env.SHARED_TEST_SHOPPER_PASSWORD, []),
  ],
  clients: [{
    clientId: env.OIDC_CLIENT_ID,
    secret: env.OIDC_CLIENT_SECRET,
    protocol: 'openid-connect',
    publicClient: false,
    standardFlowEnabled: true,
    directAccessGrantsEnabled: false,
    redirectUris: [env.SHARED_TEST_ORIGIN + '/login/oauth2/code/supermarket'],
    protocolMappers: [{
      name: 'SuperMarket groups',
      protocol: 'openid-connect',
      protocolMapper: 'oidc-group-membership-mapper',
      config: { 'claim.name': 'groups', 'id.token.claim': 'true', 'full.path': 'false' },
    }],
  }],
}));
JS
openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj /CN=localhost \
  -addext subjectAltName=IP:127.0.0.1 -keyout "$work_dir/key.pem" -out "$work_dir/cert.pem" 2>/dev/null

chmod 644 "$work_dir/realm.json"
docker run --detach --name "$keycloak" -p 127.0.0.1:8180:8080 \
  --mount "type=bind,src=$work_dir/realm.json,dst=/opt/keycloak/data/import/supermarket-realm.json,readonly" \
  quay.io/keycloak/keycloak:26.8.2 start-dev --import-realm >/dev/null
docker run --detach --name "$postgres" -p 127.0.0.1:55432:5432 \
  -e POSTGRES_USER -e POSTGRES_PASSWORD \
  --mount "type=bind,src=$PWD/infra/init-databases.sql,dst=/docker-entrypoint-initdb.d/init-databases.sql,readonly" \
  postgres:16-alpine >/dev/null

for (( attempt=0; attempt<60; attempt++ )); do
  if docker exec "$postgres" pg_isready -h 127.0.0.1 -U "$POSTGRES_USER" -d billing_db >/dev/null 2>&1; then
    break
  fi
  sleep 1
done

db() {
  docker exec -i "$postgres" psql -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" "$@"
}

wait_for_http() {
  if ! curl -fs --retry 60 --retry-all-errors --retry-delay 2 --max-time 5 "$1" >/dev/null; then
    echo "Timed out waiting for $1" >&2
    return 1
  fi
}

provision() {
  db -d "${1}_db" -v "runtime_role=${1}_runtime" -v "migration_role=${1}_migration" \
    < infra/provision-service-db.sql >/dev/null
}

for service in product inventory billing; do
  runtime_password=$(openssl rand -hex 24)
  migration_password=$(openssl rand -hex 24)
  db -d postgres >/dev/null <<SQL
CREATE ROLE ${service}_runtime LOGIN PASSWORD '$runtime_password';
CREATE ROLE ${service}_migration LOGIN PASSWORD '$migration_password';
SQL
  provision "$service"
  prefix="${service^^}"
  export "${prefix}_DB_URL=jdbc:postgresql://127.0.0.1:55432/${service}_db"
  export "${prefix}_DB_USERNAME=${service}_runtime" "${prefix}_DB_PASSWORD=$runtime_password"
  export "${prefix}_FLYWAY_USERNAME=${service}_migration" "${prefix}_FLYWAY_PASSWORD=$migration_password"
done

export SPRING_PROFILES_ACTIVE=shared
export PRODUCT_SERVICE_URL=http://127.0.0.1:8081
export INVENTORY_SERVICE_URL=http://127.0.0.1:8082
export BILLING_SERVICE_URL=http://127.0.0.1:8083

for module in product-service inventory-service cart-billing-service; do
  setsid mvn -B -ntp -pl "$module" org.springframework.boot:spring-boot-maven-plugin:3.3.4:run >"$work_dir/$module.log" 2>&1 &
  pids+=("$!")
done
wait_for_http "$OIDC_ISSUER_URI/.well-known/openid-configuration"
setsid mvn -B -ntp -pl api-gateway org.springframework.boot:spring-boot-maven-plugin:3.3.4:run >"$work_dir/api-gateway.log" 2>&1 &
pids+=("$!")

for url in "$PRODUCT_SERVICE_URL/api/v1/products" "$INVENTORY_SERVICE_URL/api/v1/stocks" \
  "$BILLING_SERVICE_URL/api/v1/carts/health" "http://127.0.0.1:8080/api/v1/session"; do
  wait_for_http "$url"
done
for service in product inventory billing; do
  provision "$service"
  privileges_ok=$(db -At -d "${service}_db" <<SQL
SELECT
  NOT has_schema_privilege('${service}_runtime', 'public', 'CREATE')
  AND NOT has_table_privilege('${service}_runtime', 'public.flyway_schema_history', 'SELECT, INSERT, UPDATE, DELETE')
  AND has_schema_privilege('${service}_migration', 'public', 'CREATE')
  AND NOT EXISTS (
    SELECT 1 FROM pg_database
    WHERE datname IN ('product_db', 'inventory_db', 'billing_db')
      AND datname <> current_database()
      AND (has_database_privilege('${service}_runtime', datname, 'CONNECT')
           OR has_database_privilege('${service}_migration', datname, 'CONNECT'))
  );
SQL
)
  if [[ "$privileges_ok" != t ]]; then
    echo "Unexpected PostgreSQL grants for $service" >&2
    exit 1
  fi
done
echo 'PostgreSQL service roles and Flyway isolation passed.'
node supermarket-ui/tests/shared.browser.mjs
