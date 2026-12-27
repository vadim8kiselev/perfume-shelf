"""Run fixture checkout through the packaged CLI using disposable PostgreSQL."""
import concurrent.futures
import copy
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
from zipfile import ZipFile

assert os.environ.get("DATABASE_URL", "").startswith("jdbc:postgresql://127.0.0.1:"), "Use a disposable local database"
jar = str(Path(sys.argv[1]).resolve())
root = Path(__file__).resolve().parents[1]
sample = json.loads((root / "fixtures/telegram/quote.json").read_text())
bot = 9000000001
user = sample["message"]["from"]["id"]

def invoke(update, directory, name, expected=True, bot_id=bot):
    path = directory / (name + ".json")
    path.write_text(json.dumps(update))
    result = subprocess.run(["java", "-jar", jar, "--spring.profiles.active=telegram-fixture",
        "--shelf.telegram.bot-id=" + str(bot_id), "--shelf.telegram.fixture=" + str(path)],
        stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, timeout=40)
    if not expected:
        assert result.returncode != 0, "Invalid update was accepted"
        return None
    assert result.returncode == 0, result.stdout[-2500:]
    line = next(line for line in result.stdout.splitlines() if line.startswith("TELEGRAM_FIXTURE_RESULT "))
    return json.loads(line.split(" ", 1)[1])

def confirm(update_id, data, actor=user, bot_id=bot):
    return {"update_id": update_id, "callback_query": {
        "id": str(update_id), "from": {"id": actor, "is_bot": False},
        "message": {"message_id": 2, "from": {"id": bot_id, "is_bot": True},
                    "chat": {"id": actor, "type": "private"}},
        "data": data}}

with tempfile.TemporaryDirectory() as folder:
    directory = Path(folder)
    with ZipFile(jar) as archive:
        driver_path = next(p for p in archive.namelist() if p.startswith("BOOT-INF/lib/postgresql-") and p.endswith(".jar"))
        driver = directory / Path(driver_path).name
        driver.write_bytes(archive.read(driver_path))
    def db(*args):
        subprocess.run(["java", "-cp", str(driver), str(root / "scripts" / "DemoDatabaseCheck.java"), *map(str,args)], check=True, timeout=20)

    quote = invoke(sample, directory, "quote")
    assert quote["quote"]["amountCents"] == 6000
    assert quote["confirmationData"] == "confirm:" + quote["quote"]["id"]
    db("price", 4000)
    assert invoke(sample, directory, "quote-replay") == quote

    different = copy.deepcopy(sample)
    different["message"]["text"] = "/quote quiet-library"
    invoke(different, directory, "update-conflict", False)
    group = copy.deepcopy(sample)
    group["update_id"] += 1
    group["message"]["chat"]["type"] = "group"
    invoke(group, directory, "group", False)
    invoke(confirm(10100, quote["confirmationData"], user + 1), directory, "other-user", False)
    invoke(confirm(10101, quote["confirmationData"], bot_id=bot + 1), directory, "other-bot", False, bot_id=bot + 1)
    invoke(confirm(10102, "cancel:" + quote["quote"]["id"]), directory, "not-confirmed", False)

    update = confirm(10200, quote["confirmationData"])
    with concurrent.futures.ThreadPoolExecutor(2) as executor:
        results = list(executor.map(lambda i: invoke(update, directory, "confirm-" + str(i)), range(2)))
    assert results[0] == results[1] and results[0]["created"]
    order = results[0]["order"]
    assert order["amountCents"] == 6000
    assert invoke(update, directory, "confirm-replay") == results[0]
    second = invoke(confirm(10201, quote["confirmationData"]), directory, "second-confirm")
    assert second["order"] == order and not second["created"]
    db("order", quote["quote"]["id"], order["id"], order["amountCents"])
    db("outbox", order["id"], quote["quote"]["id"], order["amountCents"])
    print("Telegram fixture checkout: private actor scope, stable quote, conflicts, concurrent replay, one order and outbox passed")
