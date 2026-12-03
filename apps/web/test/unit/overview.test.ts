import type { components } from "@geomaster/api-contract";
import { describe, expect, it } from "vitest";

import { outlookData, scoreCard, windowNote } from "@/lib/overview";

type Summary = components["schemas"]["ScoreSummaryView"];
type History = components["schemas"]["ScoreHistoryView"];

const ready = (over: Partial<Summary> = {}): Summary => ({
  state: "ready",
  answers: 120,
  answersWithoutData: 0,
  minAnswers: 30,
  score: { value: 31.86, low: 25.04, high: 38.95, n: 120, sufficient: true },
  window: [
    { scanId: "a", status: "completed" },
    { scanId: "b", status: "completed" },
  ],
  ...over,
});

describe("overview mapping (specs/dashboard T2)", () => {
  it("shows the empty state before any analysed scan (REQ-13)", () => {
    expect(scoreCard(undefined)).toEqual({ kind: "empty", scanning: false });
    expect(scoreCard({ state: "no_data" })).toEqual({ kind: "empty", scanning: false });
    expect(scoreCard({ state: "scanning" })).toEqual({ kind: "empty", scanning: true });
  });

  it("rounds the score and its range for display (REQ-9)", () => {
    expect(scoreCard(ready())).toEqual({ kind: "score", value: 31.9, low: 25, high: 39 });
  });

  it("falls back to InsufficientData with the count and threshold (REQ-12)", () => {
    expect(scoreCard(ready({ score: { n: 12, sufficient: false } }))).toEqual({ kind: "insufficient", count: 12, min: 30 });
  });

  it("notes partial scans and answers without data (REQ-14)", () => {
    expect(windowNote(ready())).toBeNull();
    expect(windowNote(ready({ answersWithoutData: 3, window: [{ status: "partial" }, { status: "completed" }] }))).toEqual({
      partialScans: 1,
      withoutData: 3,
      answers: 120,
    });
    expect(windowNote({ state: "scanning" })).toBeNull();
  });

  it("draws sufficient points only and remaps version markers to them", () => {
    const history: History = {
      points: [
        { finishedAt: "2026-11-01T10:00:00Z", value: 20, low: 15, high: 25, n: 40, sufficient: true },
        { finishedAt: "2026-11-08T10:00:00Z", n: 10, sufficient: false },
        { finishedAt: "2026-11-15T10:00:00Z", value: 24.44, low: 19, high: 30, n: 80, sufficient: true },
      ],
      markers: [{ at: 2, changes: [{ kind: "extractor", from: "v1", to: "v2" }] }],
      projection: undefined,
    };
    const out = outlookData(history, (iso) => iso.slice(5, 10), (c) => `${c.kind} ${c.to}`);
    expect(out.points).toEqual([
      { label: "11-01", value: 20, low: 15, high: 25 },
      { label: "11-15", value: 24.4, low: 19, high: 30 },
    ]);
    expect(out.markers).toEqual([{ at: 1, label: "extractor v2" }]);
    expect(out.projection).toBeUndefined();
  });

  it("drops markers on dropped or first points and keeps a full projection", () => {
    const history: History = {
      points: [
        { finishedAt: "2026-11-01T10:00:00Z", value: 20, low: 15, high: 25, n: 40, sufficient: true },
        { finishedAt: "2026-11-08T10:00:00Z", value: 22, low: 17, high: 27, n: 40, sufficient: true },
      ],
      markers: [{ at: 0, changes: [{ kind: "formula", to: "2" }] }],
      projection: { steps: 4, low: 25, high: 31 },
    };
    const out = outlookData(history, (iso) => iso, () => "x");
    expect(out.markers).toEqual([]);
    expect(out.projection).toEqual({ steps: 4, low: 25, high: 31 });
  });
});
