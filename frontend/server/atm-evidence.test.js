// @vitest-environment node
import {describe, expect, it} from "vitest";
import {mkdtemp, rm, writeFile} from "node:fs/promises";
import {tmpdir} from "node:os";
import path from "node:path";
import {readAtmPaymentSnapshot} from "./atm-evidence.js";

const valid = {
    source: "payment_lifecycle", exportedAt: "2026-11-18T17:00:00Z",
    payments: [{paymentId:"1883a2b5-13a4-487f-a496-879e86dc9e7a",
        terminalId:"ATM00001",rrn:"SYN000000001",stan:1234,amountMinor:15000,
        authorizationStatus:"APPROVED",issuerResponseCode:"00",
        dispenseStatus:"NOT_STARTED",reversalStatus:"NOT_REQUIRED",
        updatedAt:"2026-11-18T17:00:00Z",rawIsoPayload:"SENSITIVE-NOT-EXPOSED"}],
};

describe("read-only synthetic ATM payment snapshot", () => {
    it("returns not available without an installed local export", async () => {
        expect(await readAtmPaymentSnapshot("")).toEqual({
            available: false, exportedAt: null, payments: [],
        });
    });

    it("returns whitelisted persisted payment status fields only", async () => {
        const dir = await mkdtemp(path.join(tmpdir(), "atm-evidence-"));
        try {
            const file = path.join(dir, "snapshot.json");
            await writeFile(file, JSON.stringify(valid));
            const data = await readAtmPaymentSnapshot(file);
            expect(data.available).toBe(true);
            expect(data.payments[0].rrn).toBe("SYN000000001");
            expect(data.payments[0].authorizationStatus).toBe("APPROVED");
            expect(JSON.stringify(data)).not.toContain("SENSITIVE-NOT-EXPOSED");
        } finally {
            await rm(dir, {recursive:true,force:true});
        }
    });

    it("rejects an invalid ledger status instead of showing fabricated results", async () => {
        const dir = await mkdtemp(path.join(tmpdir(), "atm-evidence-"));
        try {
            const file = path.join(dir, "snapshot.json");
            const broken = structuredClone(valid);
            broken.payments[0].authorizationStatus = "PAID";
            await writeFile(file, JSON.stringify(broken));
            await expect(readAtmPaymentSnapshot(file)).rejects.toThrow(/Invalid ATM snapshot record/);
        } finally {
            await rm(dir, {recursive:true,force:true});
        }
    });
});
