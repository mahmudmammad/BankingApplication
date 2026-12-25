"""Create one 1 AZN demo deposit and check its receipt in local Mailpit."""
import json
import os
import subprocess
from pathlib import Path
import time
import uuid
from urllib.request import Request, urlopen


def local_url(port_name, default_port):
    helper = Path(__file__).with_name("local-port.sh")
    port = subprocess.check_output(["sh", helper, port_name, default_port], text=True).strip()
    return "http://127.0.0.1:" + port


API = local_url("BANKING_PORT", "8080")
MAILPIT = local_url("MAILPIT_PORT", "8025")


def read_json(request):
    with urlopen(request, timeout=5) as response:
        return json.load(response)


def deposit(account_id, idempotency_key):
    request = Request(
        API + "/api/transactions/deposit",
        data=json.dumps({"accountId": account_id, "amount": 1}).encode(),
        headers={
            "Authorization": "Bearer " + os.environ["ADMIN_TOKEN"],
            "Idempotency-Key": idempotency_key,
            "Content-Type": "application/json",
        },
    )
    return read_json(request)["id"]


def count_receipts(transaction_id):
    results = read_json(MAILPIT + "/api/v1/search?query=" + transaction_id)
    return len(results["messages"])


def main():
    account_id = str(uuid.UUID(os.environ["DEMO_ACCOUNT_ID"]))
    idempotency_key = str(uuid.uuid4())
    transaction_id = deposit(account_id, idempotency_key)
    print("Demo deposit committed. Transaction ID:", transaction_id)
    if deposit(account_id, idempotency_key) != transaction_id:
        raise SystemExit("The duplicate request returned a different transaction ID")
    for _ in range(60):
        if count_receipts(transaction_id):
            time.sleep(5)
            if count_receipts(transaction_id) != 1:
                raise SystemExit("Unexpected receipt count for " + transaction_id)
            print("One matching receipt found after retrying the deposit.")
            return
        time.sleep(1)
    raise SystemExit("Receipt did not arrive. Check the outbox, Kafka and notification logs.")


if __name__ == "__main__":
    main()
