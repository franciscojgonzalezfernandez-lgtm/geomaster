export type DemoPart = { kind: "text" | "brand" | "rival"; words: string[] };

/**
 * Splits a demo answer into plain text, the brand mention (`[Brand]`) and rival mentions (`((Rival))`; curly braces are ICU placeholders),
 * each as its words, so the landing can reveal it word by word and highlight the mentions.
 */
export function parseDemoAnswer(answer: string): DemoPart[] {
  return answer
    .split(/(\[[^\]]+\]|\(\([^)]+\)\))/)
    .map((chunk): DemoPart => {
      if (chunk.startsWith("[") && chunk.endsWith("]")) return { kind: "brand", words: chunk.slice(1, -1).split(/\s+/) };
      if (chunk.startsWith("((") && chunk.endsWith("))")) return { kind: "rival", words: chunk.slice(2, -2).split(/\s+/) };
      return { kind: "text", words: chunk.trim().split(/\s+/).filter(Boolean) };
    })
    .filter((part) => part.words.length > 0);
}
