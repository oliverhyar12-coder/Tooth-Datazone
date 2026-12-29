#!/usr/bin/env python3
"""Compare register SQL shapes on a reproducible synthetic fixture. No device or clinic file."""
import json
from pathlib import Path
import re
import sqlite3
from statistics import median
from subprocess import check_output
from time import process_time_ns

root = Path(__file__).resolve().parents[1]
source = Path("app/src/main/java/com/datazone/tooth/data/database/PatientDao.kt")
legacy = check_output(["git", "show", f"7107613bc3a2bd5566b32a7ea53aa2d3908213a7:{source}"],
                      cwd=root, text=True)
current = (root / source).read_text()
fixture = (root / "app/src/sharedTest/java/com/datazone/tooth/RegisterFixture.kt").read_text()
schema = json.loads((root / "app/schemas/com.datazone.tooth.data.database.ToothDatabase/8.json").read_text())
db = sqlite3.connect(":memory:")
for table in schema["database"]["entities"]:
    for item in [table, *table.get("indices", [])]:
        db.execute(item["createSql"].replace("${TABLE_NAME}", table["tableName"]))
db.execute(fixture.split('execSQL("""')[1].split('"""')[0], (10000,))


def columns(code):
    return re.search(r'SUMMARY = "([^"]+)"', code).group(1)


before = columns(legacy) + legacy.split('LIST = SUMMARY + """')[1].split('"""')[0] + 'registered DESC, id DESC LIMIT :limit'
after = columns(current) + "WHERE archived=?"
tail = " ORDER BY registered DESC,id DESC LIMIT ?"
defaults = dict(archived=0, gender="", alerts=0, allergy=0, bornAfter="", fromDay="", untilDay="9999-12-31",
                plans=0, digits="", term="", limit=50)


def run(sql, args):
    return db.execute(sql, args).fetchall()


def timing(sql, args):
    samples = []
    for i in range(36):
        start = process_time_ns()
        run(sql, args)
        samples.append(process_time_ns() - start)
    return median(samples[5:]) / 1_000


def compare(label, settings, predicate, args, start=0):
    new_sql = after + predicate + tail
    old_rows = run(before, settings)[start:]
    new_rows = run(new_sql, args)
    assert old_rows and old_rows == [row[:6] for row in new_rows[:50]]
    plan = db.execute("EXPLAIN QUERY PLAN " + new_sql, args).fetchall()
    print(label, "old_us", timing(before, settings), "new_us", timing(new_sql, args), plan[0][-1])


print("SQLite", sqlite3.sqlite_version, "CPU time in microseconds, median of 31 after five warmups")
compare("first page", defaults, "", (0, 51))
compare("ID", dict(defaults, term="td-009999"), " AND id=?", (0, 9999, 51))
compare("name infix", dict(defaults, term="ample 499"), " AND (instr(nameKey,?)>0 OR instr(emailKey,?)>0)",
        (0, "ample 499", "ample 499", 51))
cursor = run(before, dict(defaults, limit=9950))[-1]
compare("last page", dict(defaults, limit=10000), " AND (registered,id)<(?,?)", (0, cursor[5], cursor[0], 51), 9950)
db.close()
