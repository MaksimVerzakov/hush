#!/usr/bin/env node
/**
 * Validates Before/After UI screenshots for PRs touching visual Android UI files.
 *
 * Enforces:
 * 1. Non-visual state files (HushViewModel.kt, HushUiState.kt) do not trigger screenshot checks.
 * 2. Behavior-only UI PRs can opt out explicitly via `- [x] No visual changes` or label `no-visual-change`.
 * 3. Visual UI PRs must embed Before/After `<img>` tags from `origin/pr-assets` with:
 *    - Identical explicit `width="..."` attributes so GitHub renders equal-width columns.
 *    - Identical source pixel dimensions (`W x H`) for every Before/After pair.
 *    - Non-identical SHA-256 content hashes (rejects identical Before/After images).
 */
import { execFileSync } from 'node:child_process';
import crypto from 'node:crypto';
import path from 'node:path';
import process from 'node:process';

function gitBuffer(args) {
  return execFileSync('git', args, { stdio: ['ignore', 'pipe', 'pipe'] });
}

function gitText(args) {
  return gitBuffer(args).toString('utf8').trim();
}

function readImageDimensions(buf, filePath) {
  // PNG: 8-byte signature + IHDR chunk (width at 16..19, height at 20..23, big-endian)
  if (
    buf.length >= 24 &&
    buf[0] === 0x89 &&
    buf[1] === 0x50 &&
    buf[2] === 0x4e &&
    buf[3] === 0x47
  ) {
    return { width: buf.readUInt32BE(16), height: buf.readUInt32BE(20) };
  }

  // WebP: RIFF....WEBP
  if (
    buf.length >= 30 &&
    buf.toString('ascii', 0, 4) === 'RIFF' &&
    buf.toString('ascii', 8, 12) === 'WEBP'
  ) {
    const chunk = buf.toString('ascii', 12, 16);
    if (chunk === 'VP8X' && buf.length >= 30) {
      const width = 1 + (buf[24] | (buf[25] << 8) | (buf[26] << 16));
      const height = 1 + (buf[27] | (buf[28] << 8) | (buf[29] << 16));
      return { width, height };
    }
    if (chunk === 'VP8L' && buf.length >= 25) {
      const bits = buf.readUInt32LE(21);
      return { width: (bits & 0x3fff) + 1, height: ((bits >> 14) & 0x3fff) + 1 };
    }
    if (chunk === 'VP8 ' && buf.length >= 30) {
      return {
        width: buf.readUInt16LE(26) & 0x3fff,
        height: buf.readUInt16LE(28) & 0x3fff,
      };
    }
  }

  // JPEG: scan SOF0/SOF1/SOF2 markers
  if (buf.length >= 4 && buf[0] === 0xff && buf[1] === 0xd8) {
    let offset = 2;
    while (offset + 9 < buf.length) {
      if (buf[offset] !== 0xff) break;
      const marker = buf[offset + 1];
      if (marker === 0xc0 || marker === 0xc1 || marker === 0xc2) {
        return {
          height: buf.readUInt16BE(offset + 5),
          width: buf.readUInt16BE(offset + 7),
        };
      }
      const len = buf.readUInt16BE(offset + 2);
      if (len < 2) break;
      offset += 2 + len;
    }
  }

  throw new Error(`Unsupported or corrupted image format for ${filePath}`);
}

function fail(message) {
  console.error(`ERROR: ${message}`);
  process.exit(1);
}

const prBody = process.env.PR_BODY ?? '';
const prLabels = (process.env.PR_LABELS ?? '')
  .split(/\r?\n/)
  .map((s) => s.trim().toLowerCase())
  .filter(Boolean);
const baseSha = process.env.BASE_SHA ?? '';
const headSha = process.env.HEAD_SHA ?? '';

if (!baseSha || !headSha) {
  fail('BASE_SHA and HEAD_SHA environment variables are required.');
}

const uiFilesRaw = gitText([
  'diff',
  '--name-only',
  `${baseSha}...${headSha}`,
  '--',
  'app/src/main/kotlin/io/github/maksimverzakov/hush/ui/',
  'app/src/main/res/drawable/',
  'app/src/main/res/mipmap-anydpi-v26/',
  ':!app/src/main/kotlin/io/github/maksimverzakov/hush/ui/HushViewModel.kt',
  ':!app/src/main/kotlin/io/github/maksimverzakov/hush/ui/HushUiState.kt',
]);

const uiFiles = uiFilesRaw ? uiFilesRaw.split(/\r?\n/).filter(Boolean) : [];
if (uiFiles.length === 0) {
  console.log('ℹ No visual UI files changed; Before/After screenshots not required.');
  process.exit(0);
}

console.log('Visual UI files changed:');
for (const file of uiFiles) {
  console.log(`  - ${file}`);
}

// Strip HTML comments before inspecting checkboxes/images so template comments never false-match
const cleanBody = prBody.replace(/<!--[\s\S]*?-->/g, '');

const hasNoVisualLabel = prLabels.includes('no-visual-change');
const hasNoVisualCheckbox = /^\s*-\s*\[x\]\s*no visual changes\b/im.test(cleanBody);
if (hasNoVisualLabel || hasNoVisualCheckbox) {
  console.log('✓ Non-visual UI change declared (no-visual-change); skipping Before/After screenshot check.');
  process.exit(0);
}

const hasBefore = /\bbefore\b/i.test(cleanBody);
const hasAfter = /\bafter\b/i.test(cleanBody);
if (!hasBefore || !hasAfter) {
  fail(
    'UI PRs require Before/After screenshots hosted on the `pr-assets` branch (or check `- [x] No visual changes` if pixels are unchanged).',
  );
}

// Ensure every screenshot table row uses a 2-column `| Before | After |` layout so mobile GitHub renders 50/50 widths
for (const line of cleanBody.split(/\r?\n/)) {
  if (!line.includes('blob/pr-assets/')) continue;
  const trimmed = line.trim();
  if (trimmed.startsWith('|') && trimmed.endsWith('|')) {
    const cells = trimmed.slice(1, -1).split('|');
    if (cells.length !== 2) {
      fail(
        'Use 2-column `| Before | After |` tables (with `### <State>` headings above) instead of 3+ column tables so Before/After images render at identical 50/50 width on mobile GitHub.',
      );
    }
  }
}

// Reject raw markdown image syntax for pr-assets so widths are explicitly matched via <img>
if (/!\[[^\]]*\]\([^)]*blob\/pr-assets\/[^)]+\)/i.test(cleanBody)) {
  fail(
    'Use `<img src=".../blob/pr-assets/..." width="260" />` with identical `width` attributes instead of Markdown `![]()` so Before/After columns render at the same visual size.',
  );
}

const imgTags = [...cleanBody.matchAll(/<img\b[^>]*>/gi)].map((m) => m[0]);
const embedded = [];
for (const tag of imgTags) {
  const srcMatch = tag.match(/\bsrc\s*=\s*["']([^"']+)["']/i);
  if (!srcMatch) continue;
  const src = srcMatch[1];
  const assetMatch = src.match(/blob\/pr-assets\/([^?"'\s)]+)/i);
  if (!assetMatch) continue;

  const widthMatch = tag.match(/\bwidth\s*=\s*["']?(\d+)(?:px)?["']?/i);
  if (!widthMatch) {
    fail(
      `Every Before/After <img> tag must set an explicit width attribute (e.g. width="260") for equal side-by-side sizing. Missing on: ${tag}`,
    );
  }
  const heightMatch = tag.match(/\bheight\s*=\s*["']?(\d+)(?:px)?["']?/i);
  const relPath = decodeURIComponent(assetMatch[1]);
  embedded.push({
    relPath,
    fileName: path.basename(relPath),
    displayWidth: Number(widthMatch[1]),
    displayHeight: heightMatch ? Number(heightMatch[1]) : null,
  });
}

if (embedded.length < 2) {
  fail(
    'UI PRs require at least one Before and one After `<img src=".../blob/pr-assets/..." width="260" />` screenshot (or check `- [x] No visual changes`).',
  );
}

// Ensure all Before/After <img> tags render at the exact same visual size in GitHub
const distinctWidths = [...new Set(embedded.map((e) => e.displayWidth))];
if (distinctWidths.length > 1) {
  fail(
    `All Before/After <img> tags must use the same width attribute so columns align identically (found widths: ${distinctWidths.join(', ')}).`,
  );
}
const distinctHeights = [...new Set(embedded.map((e) => e.displayHeight))];
if (distinctHeights.length > 1) {
  fail(
    'All Before/After <img> tags must use the same height attribute (or omit height on all of them) so columns align identically.',
  );
}

// Load bytes, hashes, and pixel dimensions from origin/pr-assets
const inspected = embedded.map((entry) => {
  let buf;
  try {
    buf = gitBuffer(['show', `origin/pr-assets:${entry.relPath}`]);
  } catch {
    fail(`Screenshot '${entry.relPath}' was not found on origin/pr-assets. Upload it with scripts/upload-pr-screenshots.mjs.`);
  }
  const sha256 = crypto.createHash('sha256').update(buf).digest('hex');
  const dims = readImageDimensions(buf, entry.relPath);
  return { ...entry, sha256, ...dims };
});

// Pair before-<key> / after-<key> when named conventionally; otherwise pair sequentially
const beforeMap = new Map();
const afterMap = new Map();
for (const item of inspected) {
  const beforeMatch = item.fileName.match(/^before[-_](.+)$/i);
  const afterMatch = item.fileName.match(/^after[-_](.+)$/i);
  if (beforeMatch) beforeMap.set(beforeMatch[1].toLowerCase(), item);
  if (afterMatch) afterMap.set(afterMatch[1].toLowerCase(), item);
}

const pairs = [];
for (const [key, beforeItem] of beforeMap.entries()) {
  const afterItem = afterMap.get(key);
  if (afterItem) {
    pairs.push([beforeItem, afterItem]);
  }
}

if (pairs.length === 0) {
  if (inspected.length % 2 !== 0) {
    fail(
      `Expected matching Before/After screenshot pairs (e.g. before-paused.png & after-paused.png), found ${inspected.length} image(s).`,
    );
  }
  for (let i = 0; i < inspected.length; i += 2) {
    pairs.push([inspected[i], inspected[i + 1]]);
  }
}

for (const [beforeItem, afterItem] of pairs) {
  if (beforeItem.width !== afterItem.width || beforeItem.height !== afterItem.height) {
    fail(
      `Before/After pixel dimensions mismatch: '${beforeItem.fileName}' is ${beforeItem.width}x${beforeItem.height} while '${afterItem.fileName}' is ${afterItem.width}x${afterItem.height}. Render both with the same viewport/method.`,
    );
  }
  if (beforeItem.sha256 === afterItem.sha256) {
    fail(
      `Before/After screenshots are byte-identical ('${beforeItem.fileName}' and '${afterItem.fileName}'). If this PR makes no visual changes, check '- [x] No visual changes' instead of uploading identical images.`,
    );
  }
}

const uniqueHashes = new Set(inspected.map((i) => i.sha256));
if (uniqueHashes.size < 2) {
  fail(
    'All embedded screenshots are byte-identical. Upload distinct Before/After screenshots or check `- [x] No visual changes`.',
  );
}

console.log(
  `✓ Verified ${pairs.length} Before/After screenshot pair(s): uniform display width (${distinctWidths[0]}px), matching source dimensions, and distinct image content.`,
);
