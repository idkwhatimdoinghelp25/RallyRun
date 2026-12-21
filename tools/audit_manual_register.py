"""Reconcile checked-in DTC evidence against the private SHA-bound page-text cache.

Automated extraction checks only: never mark a source/procedure as human reviewed.
Reports include source identities/page numbers, not full manual text or private paths.
"""
import argparse
import collections
import gzip
import hashlib
import json
import pathlib
import re

from build_manual_register import ASSETS, headings, quotation, table_rows


def audit(cache):
    report = {"schema": 1, "audit_status": "incomplete", "method": "automated_cached_text_reconciliation",
              "limitations": ["Not independent PDF/image or OCR verification", "No complete-table-discovery claim",
                              "No human applicability, procedure, cross-reference or safety audit"], "models": []}
    for model in ("VT", "VX", "VY"):
        catalog_path = ASSETS / f"model-{model.lower()}.json"
        register_path = ASSETS / f"dtc-{model.lower()}.json"
        catalog = json.loads(catalog_path.read_text())
        data = json.loads(register_path.read_text())
        assert data["audit_status"] == "extracted_pending_review"
        counts = collections.Counter()
        details = []
        for doc in catalog["documents"]:
            rows = [r for r in data["entries"] if r["doc"] == doc["id"]]
            tables = [t for t in data["tables"] if t["doc"] == doc["id"]]
            if not rows and not tables:
                continue
            with gzip.open(cache / (doc["sha256"] + ".json.gz"), "rt", encoding="utf8") as stream:
                text = json.load(stream)
            assert text["sha256"] == doc["sha256"] and len(text["pages"]) == doc["pages"]
            pages = text["pages"]
            counts["source_documents_checked"] += 1
            for table in tables:
                extracted = table_rows(pages[table["page"] - 1])
                saved = sorted((r for r in rows if r["table_page"] == table["page"]), key=lambda r: r["source_row"])
                assert [(r["code"], r["description"]) for r in saved] == [(r["code"], r["description"]) for r in extracted]
                assert [r["code"] for r in saved] == table["codes"]
                counts["table_pages_reconciled"] += 1
                details.append({"source": doc["source"], "sha256": doc["sha256"], "pdf_page": table["page"],
                                "rows": len(saved), "ordered_row_reconciliation": "pass",
                                "applicability_review": "pending"})
            for row in rows:
                candidates = [row["table_page"]] if row["table_page"] else row["heading_pages"]
                assert any(quotation(row["description"]) in quotation(pages[p - 1]) for p in candidates), (model, row["code"], doc["source"])
                counts["descriptions_quoted_on_source_page"] += 1
                for page in row["heading_pages"]:
                    assert any(h["code"] == row["code"] for h in headings(pages[page - 1])), (model, row["code"], page)
                    counts["heading_links_reconciled"] += 1
                if row["evidence"] == "table" and not row["heading_pages"]:
                    counts["table_rows_without_procedure_heading"] += 1
                if row["context_warning"]:
                    counts["rows_with_unresolved_context_warning"] += 1
        report["models"].append({"model": model, "catalog_sha256": hashlib.sha256(catalog_path.read_bytes()).hexdigest(),
                                 "register_sha256": hashlib.sha256(register_path.read_bytes()).hexdigest(),
                                 **dict(counts), "detected_tables": details})
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--text-cache", required=True, type=pathlib.Path)
    parser.add_argument("--report", required=True, type=pathlib.Path)
    args = parser.parse_args()
    result = audit(args.text_cache)
    args.report.write_text(json.dumps(result, indent=2) + "\n")
    for model in result["models"]:
        print(json.dumps({k: v for k, v in model.items() if k != "detected_tables"}), flush=True)
    print("Automated checks complete; manual/procedure/applicability audit remains incomplete.", flush=True)


if __name__ == "__main__":
    main()