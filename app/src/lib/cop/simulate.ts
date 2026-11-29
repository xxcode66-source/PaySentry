export const MATCH_LABELS: Record<number, string> = {
  0: "NOT FOUND",
  1: "NO MATCH",
  2: "CLOSE MATCH",
  3: "FULL MATCH",
} as const;

export type MatchResult = 0 | 1 | 2 | 3;

const normalize = (value: string): string => {
  let normalized = "";
  let lastWasSpace = true;

  for (const char of value) {
    const code = char.charCodeAt(0);
    const lowerCode = code >= 65 && code <= 90 ? code + 32 : code;
    const isLetterOrDigit =
      (lowerCode >= 97 && lowerCode <= 122) || (lowerCode >= 48 && lowerCode <= 57);

    if (isLetterOrDigit) {
      normalized += String.fromCharCode(lowerCode);
      lastWasSpace = false;
    } else if (code === 32 && !lastWasSpace) {
      normalized += " ";
      lastWasSpace = true;
    }
  }

  return normalized.endsWith(" ") ? normalized.slice(0, -1) : normalized;
};

export function levenshtein(a: string, b: string): number {
  let previous = Array.from({ length: b.length + 1 }, (_, index) => index);
  let current = new Array<number>(b.length + 1);

  for (let i = 1; i <= a.length; i++) {
    current[0] = i;
    for (let j = 1; j <= b.length; j++) {
      const cost = a[i - 1] === b[j - 1] ? 0 : 1;
      current[j] = Math.min(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost);
    }
    [previous, current] = [current, previous];
  }

  return previous[b.length];
}

function closeThreshold(length: number): number {
  if (length >= 24) return 3;
  if (length >= 12) return 2;
  if (length >= 5) return 1;
  return 0;
}

export function predictCheck(candidates: readonly string[], name: string): {
  result: MatchResult;
  matchedAs: string;
} {
  const query = normalize(name);
  if (!query || candidates.length === 0) return { result: 0, matchedAs: "" };

  let closeMatch = "";
  for (const candidate of candidates) {
    const normalizedCandidate = normalize(candidate);
    const distance = levenshtein(query, normalizedCandidate);

    if (distance === 0) return { result: 3, matchedAs: candidate };
    if (
      !closeMatch &&
      distance <= closeThreshold(Math.max(query.length, normalizedCandidate.length))
    ) {
      closeMatch = candidate;
    }
  }

  return closeMatch
    ? { result: 2, matchedAs: closeMatch }
    : { result: 1, matchedAs: "" };
}

export function verdictExplainer(result: MatchResult, matchedAs: string): string {
  switch (result) {
    case 3:
      return `The name matches the registered identity${matchedAs ? ` “${matchedAs}”` : ""}.`;
    case 2:
      return `The name is close to${matchedAs ? ` “${matchedAs}”` : " a registered identity"}. Check it carefully before paying.`;
    case 1:
      return "This address is registered, but the name does not match any accepted identity.";
    case 0:
      return "No identity is registered for this address, or no name was provided.";
  }
}

/**
 * Typosquat / typo hint: the closest registered name at Levenshtein
 * distance 1..maxDistance from `name`, or null.
 *
 * Returns null when:
 * - the input is empty or a single character (a 1-char string is
 *   distance <= 2 from almost any 2-letter name, so warning on it
 *   would be pure noise),
 * - the input exactly matches a registered name (distance 0) — an
 *   exact match needs no hint, even if it belongs to a different payee.
 *
 * This is a hint only — the caller must never block a payment on it.
 */
export function findNearName(
  candidates: readonly string[],
  name: string,
  maxDistance = 2,
): string | null {
  const query = normalize(name);
  if (query.length < 2) return null;
  let best: string | null = null;
  let bestDist = maxDistance + 1;
  for (const candidate of candidates) {
    const normalizedCandidate = normalize(candidate);
    if (!normalizedCandidate) continue;
    if (normalizedCandidate === query) return null;
    const d = levenshtein(query, normalizedCandidate);
    if (d >= 1 && d <= maxDistance && d < bestDist) {
      best = candidate;
      bestDist = d;
    }
  }
  return best;
}
