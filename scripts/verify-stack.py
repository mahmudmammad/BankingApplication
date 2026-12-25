"""Exercise an isolated Docker stack with fictional users, then remove only that stack."""
import json
import os
from pathlib import Path
import secrets
import subprocess
import time
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen
from uuid import UUID, uuid4

ROOT = Path(__file__).resolve().parents[1]
PROJECT = "banktest" + uuid4().hex[:12]
ENV = dict(os.environ, DEMO_DB_PASSWORD=secrets.token_hex(24), BANKING_PORT="18080",
           POSTGRES_PORT="15432", KAFKA_PORT="19092", MAILPIT_PORT="18025", SMTP_PORT="11025")
API = "http://127.0.0.1:" + ENV["BANKING_PORT"]
MAILPIT = "http://127.0.0.1:" + ENV["MAILPIT_PORT"]


def compose(*arguments, capture=False):
    command = ["docker", "compose", "-f", "compose.yaml", "-f", "compose.test.yaml",
               "-p", PROJECT, "--profile", "stack", *arguments]
    result = subprocess.run(command, cwd=ROOT, env=ENV, text=True, check=True, capture_output=capture)
    return result.stdout.strip() if capture else None


def sql(statement, service="account"):
    return compose("exec", "-T", service + "-db", "psql", "-U", "banking", "-d", service + "_db",
                   "-v", "ON_ERROR_STOP=1", "-Atc", statement, capture=True)


def wait_for(description, condition, timeout=120):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        try:
            if condition():
                return
        except (URLError, TimeoutError, ConnectionError):
            pass
        time.sleep(2)
    raise RuntimeError("Timed out waiting for " + description)


def request(path, body=None, token=None, key=None):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    if key:
        headers["Idempotency-Key"] = key
    data = None if body is None else json.dumps(body).encode()
    with urlopen(Request(API + path, data=data, headers=headers), timeout=10) as response:
        return json.loads(response.read() or "null")


def api_ready():
    probe_id = str(uuid4())
    for path in ("/customers/" + probe_id, "/accounts/" + probe_id,
                 "/api/transactions/" + probe_id, "/api/audit", "/auth/login"):
        login = path == "/auth/login"
        try:
            request(path, {} if login else None)
            return False
        except HTTPError as error:
            if error.code != (400 if login else 401):
                return False
    return True


def require_forbidden(path, token):
    try:
        request(path, token=token)
    except HTTPError as error:
        if error.code == 403:
            return
        raise
    raise RuntimeError("Unexpected access to " + path)


def create_login(username, admin=False):
    credentials = {"username": username, "password": secrets.token_hex(16)}
    request("/auth/register", credentials)
    if admin:
        # Only the fixed demo operator in this newly created database is promoted.
        sql("UPDATE local_users SET role='ADMIN' WHERE username='demo_operator'", service="auth")
    return request("/auth/login", credentials)["accessToken"]


def create_account(username):
    token = create_login(username)
    customer = request("/customers", {"displayName": username}, token)
    account = request("/accounts", {"customerId": customer["id"], "accountType": "CURRENT"}, token)
    return token, account["id"]


def receipt_count(transaction_id):
    with urlopen(MAILPIT + "/api/v1/search?query=" + transaction_id, timeout=5) as response:
        return len(json.load(response)["messages"])


def verify_delivery():
    wait_for("banking API", api_ready)
    admin_token = create_login("demo_operator", admin=True)
    compose("restart", "auth-service")
    wait_for("auth restart", api_ready)
    request("/api/audit", token=admin_token)
    print("Verified pre-restart token with a fresh key lookup.")
    sender_token, source_id = create_account("demo_sender")
    recipient_token, destination_id = create_account("demo_recipient")
    require_forbidden("/accounts/" + source_id, recipient_token)
    require_forbidden("/api/audit", sender_token)
    deposit = request("/api/transactions/deposit", {"accountId": source_id, "amount": 100},
                      admin_token, "initial-funding")
    wait_for("deposit receipt", lambda: receipt_count(deposit["id"]) == 1)

    compose("stop", "kafka")
    transfer = {"sourceAccountId": source_id, "destinationAccountId": destination_id, "amount": 25}
    first = request("/transfers", transfer, sender_token, "retry-transfer")
    retry = request("/transfers", transfer, sender_token, "retry-transfer")
    transaction_id = str(UUID(first["id"]))
    if retry["id"] != transaction_id:
        raise RuntimeError("Idempotency key posted the transfer twice")
    source = request("/accounts/" + source_id, token=sender_token)
    destination = request("/accounts/" + destination_id, token=recipient_token)
    if (source["balance"], destination["balance"]) != (75, 25):
        raise RuntimeError("Incorrect balances during Kafka outage")
    pending = "SELECT COUNT(*) FROM transaction_outbox WHERE transaction_id='" + transaction_id + "'"
    if sql(pending) != "1":
        raise RuntimeError("Missing pending transfer")
    history = request("/accounts/" + destination_id + "/transactions", token=recipient_token)
    if [event["id"] for event in history] != [transaction_id]:
        raise RuntimeError("Missing or duplicate transaction history during outage")

    history_path = "/accounts/" + source_id + "/transactions?size=1&page="
    first_page = request(history_path + "0", token=sender_token)
    second_page = request(history_path + "1", token=sender_token)
    if [[event["id"] for event in page] for page in (first_page, second_page)] != [[transaction_id], [deposit["id"]]]:
        raise RuntimeError("Unexpected transaction history pages")

    compose("start", "kafka")
    wait_for("transfer receipt after broker restart", lambda: receipt_count(transaction_id) == 1)
    wait_for("outbox acknowledgement", lambda: sql(pending) == "0")
    audit_path = "/api/audit?resourceId=" + transaction_id
    wait_for("transfer audit event", lambda: request(audit_path, token=admin_token))
    audit = request(audit_path, token=admin_token)
    if len(audit) != 1 or audit[0]["action"] != "TRANSFER" or audit[0]["outcome"] != "SUCCESS":
        raise RuntimeError("Unexpected transfer audit history")

    event_id = str(UUID(audit[0]["eventId"]))
    archive_path = "/app/data/audit/" + event_id + ".json"
    wait_for("audit archive", lambda: compose("exec", "-T", "audit-service", "sh", "-c",
             'if test -f "$1"; then echo ready; fi', "check", archive_path, capture=True) == "ready")
    archived = json.loads(compose("exec", "-T", "audit-service", "cat", archive_path, capture=True))
    if archived != audit[0]:
        raise RuntimeError("Archived audit event differs from the banking API")
    time.sleep(5)
    if receipt_count(transaction_id) != 1:
        raise RuntimeError("Duplicate transfer receipt")
    print("Verified balances, pagination, retry, outage recovery, one transfer receipt and matching audit archive.")
    # Only inject malformed data into the disposable test broker.
    compose("exec", "-T", "kafka", "sh", "-ec",
            "echo invalid-event | /opt/kafka/bin/kafka-console-producer.sh "
            "--bootstrap-server kafka:29092 --topic banking.transactions.completed.v1")
    recovered = compose("exec", "-T", "kafka", "/opt/kafka/bin/kafka-console-consumer.sh",
                        "--bootstrap-server", "kafka:29092", "--from-beginning", "--max-messages", "1",
                        "--timeout-ms", "45000", "--topic", "banking.transactions.completed.v1-dlt", capture=True)
    if recovered != "invalid-event":
        raise RuntimeError("Missing malformed event in dead-letter topic")
    print("Verified dead-letter delivery.")


def main():
    if subprocess.run(["docker", "info"], stdout=subprocess.DEVNULL).returncode:
        raise SystemExit("Docker must be running for this integration test. No containers were started.")
    try:
        compose("up", "--build", "--wait", "--wait-timeout", "180")
        sql("CREATE DATABASE banking_test")
        test_env = dict(ENV, TEST_DB_URL="jdbc:postgresql://127.0.0.1:15432/banking_test",
                        DB_USER="banking", DB_PASSWORD=ENV["DEMO_DB_PASSWORD"])
        subprocess.run(["./mvnw", "test"], cwd=ROOT, env=test_env, check=True)
        verify_delivery()
    finally:
        compose("down", "--volumes")


if __name__ == "__main__":
    main()
