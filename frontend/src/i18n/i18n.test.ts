import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import ts from 'typescript';
import { describe, expect, it } from 'vitest';
import de from './de.json';
import es from './es.json';
import fr from './fr.json';
import tr from './tr.json';

const SRC = join(process.cwd(), 'src');
const DICTIONARIES: Record<string, Record<string, string>> = { tr, de, es, fr };

/** Every text the application hands to t(), rich() and plural(): the string literals of their first argument (two for plural). */
function textsInTheCode(): Set<string> {
  const texts = new Set<string>();
  const literals = (node: ts.Node): string[] => {
    if (ts.isStringLiteralLike(node)) return [node.text];
    if (ts.isConditionalExpression(node)) return [...literals(node.whenTrue), ...literals(node.whenFalse)];
    return [];
  };
  for (const file of readdirSync(SRC, { recursive: true, encoding: 'utf-8' })) {
    if (!/\.tsx?$/.test(file) || file.includes('.test.')) continue;
    const source = ts.createSourceFile(file, readFileSync(join(SRC, file), 'utf-8'), ts.ScriptTarget.Latest, true);
    const visit = (node: ts.Node): void => {
      if (ts.isCallExpression(node) && ts.isIdentifier(node.expression)) {
        const [first, second, third] = node.arguments;
        if (['t', 'rich'].includes(node.expression.text) && first) literals(first).forEach((text) => texts.add(text));
        if (node.expression.text === 'plural' && second && third) texts.add(`${literals(second)[0]}|${literals(third)[0]}`);
      }
      node.forEachChild(visit);
    };
    visit(source);
  }
  return texts;
}

const names = (text: string) => [...text.matchAll(/\{(\w+)\}/g)].map((match) => match[1]).sort();

describe.each(Object.entries(DICTIONARIES))('the %s translations', (_, dictionary) => {
  it('cover every text of the application', () => {
    expect([...textsInTheCode()].filter((text) => !dictionary[text])).toEqual([]);
  });

  it('keep the placeholders and both forms of a plural', () => {
    const broken = Object.entries(dictionary).filter(([text, translation]) => {
      if (!text.includes('|')) return String(names(text)) !== String(names(translation));
      const forms = translation.split('|');
      return forms.length !== 2 || String([...new Set(names(text))]) !== String([...new Set(names(translation))]);
    });
    expect(broken).toEqual([]);
  });
});
