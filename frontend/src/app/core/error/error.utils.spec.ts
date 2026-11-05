import { extractErrorMessage } from "./error.utils";

describe("extractErrorMessage", () => {
  it("extracts message from an Error instance", () => {
    expect(extractErrorMessage(new Error("Database failure"))).toBe(
      "Database failure",
    );
  });

  it("extracts message from a raw string error", () => {
    expect(extractErrorMessage("IPC invoke failed")).toBe("IPC invoke failed");
  });

  it("extracts message from an object with a message property", () => {
    expect(extractErrorMessage({ message: "Custom object error" })).toBe(
      "Custom object error",
    );
  });

  it("uses the fallback when an empty string or null is given", () => {
    expect(extractErrorMessage("")).toBe("Something went wrong.");
    expect(extractErrorMessage(null)).toBe("Something went wrong.");
    expect(extractErrorMessage(undefined)).toBe("Something went wrong.");
  });

  it("uses custom fallback if provided", () => {
    expect(extractErrorMessage(null, "Custom fallback")).toBe(
      "Custom fallback",
    );
  });
});

