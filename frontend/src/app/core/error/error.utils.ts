/**
 * Extracts a readable error message from an unknown thrown value.
 * Handles Error instances, primitive strings (such as those rejected by Tauri IPC),
 * and structured error objects with a message property.
 */
export function extractErrorMessage(
  error: unknown,
  fallback = "Something went wrong.",
): string {
  if (typeof error === "string") {
    const trimmed = error.trim();
    return trimmed || fallback;
  }
  if (error instanceof Error) {
    const message = error.message?.trim();
    return message || fallback;
  }
  if (
    error &&
    typeof error === "object" &&
    "message" in error &&
    typeof (error as { message: unknown }).message === "string"
  ) {
    const message = (error as { message: string }).message.trim();
    if (message) {
      return message;
    }
  }
  return fallback;
}

