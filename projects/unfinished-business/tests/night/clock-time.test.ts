import { describe, expect, it } from "vitest";
import { formatClockTime } from "../../src/night/clock-time";

describe("formatClockTime", () => {
  it.each<[number, string]>([
    [0, "12:00am"],
    [10, "12:10am"],
    [90, "1:30am"],
    [357, "5:57am"],
    [719, "11:59am"],
    [720, "12:00pm"],
  ])("shows minute %i as %s", (minute, text) => {
    expect(formatClockTime(minute)).toBe(text);
  });
});
