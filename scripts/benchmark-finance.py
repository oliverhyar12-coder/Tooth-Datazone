#!/usr/bin/env python3
"""Time equivalent queries with synthetic Room v6 data only. No device, SQLCipher or UI."""
import json
from pathlib import Path
import sqlite3
from statistics import median
from time import process_time_ns

root = Path(__file__).resolve().parents[1]
fixture = (root / "app/src/sharedTest/java/com/datazone/tooth/RegisterFixture.kt").read_text()
schema = json.loads((root / "app/schemas/com.datazone.tooth.data.database.ToothDatabase/6.json").read_text())
db = sqlite3.connect(":memory:")
db.execute("PRAGMA foreign_keys=ON")
for table in schema["database"]["entities"]:
    for item in [table, *table.get("indices", [])]:
        db.execute(item["createSql"].replace("${TABLE_NAME}", table["tableName"]))
db.execute(fixture.split('execSQL("""')[1].split('"""')[0], (10000,))
db.executescript("""
    UPDATE patients SET archived=1 WHERE id%13=0;
    INSERT INTO entries(id,kind,currency,amount,date,category,method,description,supplier,
        patientId,cadence,occurrence,archived,revision)
    SELECT id, 'CHARGE',CASE WHEN id%7=0 THEN 'LBP' ELSE 'USD' END, 5000+id,'2025-01-02',
        'Filling','CASH','','',id,'ONCE',0,id%11=0,1 FROM patients;
    INSERT INTO entries(kind,currency,amount,date,category,method,description,supplier,patientId,
        invoiceId,cadence,occurrence,archived,revision)
    SELECT 'INCOME',currency,CASE WHEN id%5=0 THEN amount ELSE 700 END,'2025-01-02',category,
        'CASH','','',patientId,id,'ONCE',0,id%17=0,1 FROM entries WHERE kind='CHARGE' AND archived=0;
    INSERT INTO entries(kind,currency,amount,date,category,method,description,supplier,
        cadence,occurrence,archived,revision)
    SELECT 'INCOME','USD',4000,'2025-01-02','Filling','CASH','','','ONCE',0,0,1 FROM patients;
""")
# Keep both sides on the same schema, indices, data and Python row conversion.
# Compute outstanding per invoice so the query follows the same payment links as reports.
paid = "COALESCE((SELECT SUM(i.amount) FROM entries i WHERE i.invoiceId=e.id AND i.archived=0),0)"
before = f"""SELECT IFNULL(e.patientId,0) AS patientId, p.name, SUM(e.amount - {paid}) AS due,
    p.archived FROM entries e JOIN patients p ON e.patientId=p.id
    WHERE e.kind='CHARGE' AND e.archived=0 AND e.currency=?
    GROUP BY e.patientId HAVING due > 0 ORDER BY 3 DESC, p.name"""
after = f"""SELECT COALESCE(SUM(e.amount - {paid}),0) FROM entries e
    WHERE e.kind='CHARGE' AND e.archived=0 AND e.currency=?"""


def candidates(extra):
    return """SELECT id,name,birthDate,phone,archived,registered,modifiedAt,nameKey,phoneDigits,emailKey
      FROM patients WHERE id!=0 AND (phoneDigits='2111111111' OR emailKey=NULLIF('', '') OR
      (birthDate='1990-01-01' """ + extra + ")) ORDER BY archived, id"


def compare(old, new):
    samples = {"before": [], "after": []}
    options = {"before": old, "after": new}
    for i in range(36):
        results = {}
        # Alternate order and discard five warm-up pairs.
        for key in list(options)[::1 if i % 2 == 0 else -1]:
            sql, args, reduce_rows = options[key]
            start = process_time_ns()
            rows = db.execute(sql, args).fetchall()
            results[key] = reduce_rows(rows)
            elapsed = process_time_ns() - start
            if i == 0:
                print(key, "rows", len(rows), "result", results[key])
            if i >= 5:
                samples[key].append(elapsed / 1e6)
        if results["before"] != results["after"]:
            raise ValueError("Query results differ")
    for name, times in samples.items():
        print(name, "median CPU ms", round(median(times), 3))


print("SQLite", sqlite3.sqlite_version, "10000 patients and",
      db.execute("SELECT COUNT(*) FROM entries").fetchone()[0], "ledger entries")
for unit in ["USD", "LBP"]:
    print(unit)
    compare((before, (unit,), lambda rows: sum(r[2] for r in rows)),
            (after, (unit,), lambda rows: rows[0][0]))

print("Duplicate candidates with a birth date shared by all 10,000 patients")
key_filter = "AND (nameKey='example 12' OR instr(nameKey,'  ')>0 OR nameKey GLOB '*[^ -~]*')"


def count_matches(rows):
    return sum(" ".join(row[1].lower().split()) == "example 12" for row in rows)


compare((candidates(""), (), count_matches), (candidates(key_filter), (), count_matches))
