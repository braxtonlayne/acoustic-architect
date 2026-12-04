// Lists translation keys that appear as string literals in src/main/java but are missing from en_us.json.
// Keys built at runtime (prefix + enum name) are checked by the unit tests instead; this catches literal keys.
// Usage: node tools/check-lang.mjs   (exit code 1 when keys are missing)
import fs from 'node:fs';
import path from 'node:path';

const langFile = 'src/main/resources/assets/acoustic_architect/lang/en_us.json';
const lang = JSON.parse(fs.readFileSync(langFile, 'utf8'));
const re = /"((?:item|message|error|commands|screen|tooltip|key|itemGroup|subtitles|gui|options)\.acoustic_architect\.[a-z0-9_.]+)"/g;
const used = new Map();

function walk(dir) {
    for (const name of fs.readdirSync(dir)) {
        const p = path.join(dir, name);
        if (fs.statSync(p).isDirectory()) {
            walk(p);
        } else if (p.endsWith('.java')) {
            const src = fs.readFileSync(p, 'utf8');
            for (const m of src.matchAll(re)) {
                if (!used.has(m[1])) {
                    used.set(m[1], path.relative('src/main/java', p).split(path.sep).join('/'));
                }
            }
        }
    }
}

walk('src/main/java');
const missing = [...used].filter(([k]) => !(k in lang) && !k.endsWith('.'));
console.log(`lang keys: ${Object.keys(lang).length}, literal keys in code: ${used.size}, missing: ${missing.length}`);
for (const [k, f] of missing) {
    console.log(`${k}  <- ${f}`);
}
process.exit(missing.length > 0 ? 1 : 0);
