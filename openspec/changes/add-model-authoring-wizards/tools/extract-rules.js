#!/usr/bin/env node
/**
 * extract-rules.js — build the CLI rule layer from ALL FOUR ground-truth sources.
 *
 * USAGE
 *   node extract-rules.js --esm-root <path-to-judo-meta-esm> [--out rules.json]
 *   node extract-rules.js --evl <dir> --ecore <file> --odesign <file> \
 *                         --menu <file> --esmutils <file> [--out rules.json]
 *   node extract-rules.js --help
 *
 * --esm-root derives all five inputs with the standard judo-meta-esm layout; any
 * individual flag overrides its derived path. No path is hardcoded, so the script is
 * portable across checkouts. If --esm-root is omitted the script also honours the
 * ESM_ROOT env var, and finally tries to locate judo-meta-esm relative to this file.
 *
 * WHY FOUR SOURCES: hand-curated prose rules failed three audits ([40] EntityType,
 * [41] relationKind, lower=0 severity). Each failure came from consulting ONE source.
 * They answer different questions and none is sufficient alone:
 *
 *   A  AFFORDANCE (Designer)  "what can I even express?"  -> absent buttons/options/pickers
 *   G  GATE       (EVL)       "what fails validation?"    -> constraint=ERROR, critique=WARNING
 *   E  STRUCTURAL (ecore)     "what must be set at all?"  -> lowerBound / defaultValueLiteral
 *   F  FACTORY    (EsmUtils)  "what is already done?"     -> auto-created => suppress next-step
 *
 * CRITICAL: the CLI bypasses the Designer, so A-only rules (Designer refuses to offer it,
 * EVL silent) are the ones where THE CLI IS THE ONLY GUARDRAIL. That class produced [41].
 */
'use strict';
const fs = require('fs');
const path = require('path');

// ------------------------------------------------------------------ arg parsing
function parseArgs(argv) {
  const a = {};
  for (let i = 2; i < argv.length; i++) {
    const t = argv[i];
    if (t === '--help' || t === '-h') a.help = true;
    else if (t.startsWith('--')) {
      const k = t.slice(2);
      const v = argv[i + 1] && !argv[i + 1].startsWith('--') ? argv[++i] : true;
      a[k] = v;
    }
  }
  return a;
}
const args = parseArgs(process.argv);

if (args.help) {
  console.log(
    `
extract-rules.js — derive the ESM authoring rule layer from Designer + EVL + ecore + factories.

  --esm-root <dir>   root of the judo-meta-esm checkout (derives all inputs below)
  --evl      <dir>   EVL validations dir   [<root>/model/src/main/epsilon/validations]
  --ecore    <file>  ecore metamodel       [<root>/model/model/esm.ecore]
  --odesign  <file>  Sirius design         [<root>/designer/description/esm.odesign]
  --menu     <file>  context-menu provider [<root>/designer/src/main/java/.../EsmContextMenuActionProvider.java]
  --esmutils <file>  factory pipelines     [<root>/model/src/main/java/.../EsmUtils.java]
  --out      <file>  output JSON           [./rules.json]
  --quiet            suppress the summary table

Env: ESM_ROOT is used when --esm-root is absent.
`.trim()
  );
  process.exit(0);
}

// ------------------------------------------------------------- path resolution
function findEsmRoot() {
  if (typeof args['esm-root'] === 'string') return path.resolve(args['esm-root']);
  if (process.env.ESM_ROOT) return path.resolve(process.env.ESM_ROOT);
  // walk up from this file looking for a sibling models/judo-meta-esm
  let d = __dirname;
  for (let i = 0; i < 8; i++) {
    const guess = path.join(d, 'models', 'judo-meta-esm');
    if (fs.existsSync(path.join(guess, 'model', 'model', 'esm.ecore'))) return guess;
    const parent = path.dirname(d);
    if (parent === d) break;
    d = parent;
  }
  return null;
}

const ESM = findEsmRoot();
const pick = (flag, ...rest) => {
  if (typeof args[flag] === 'string') return path.resolve(args[flag]);
  if (!ESM) return null;
  return path.join(ESM, ...rest);
};

const IN = {
  evl: pick('evl', 'model/src/main/epsilon/validations'),
  ecore: pick('ecore', 'model/model/esm.ecore'),
  odesign: pick('odesign', 'designer/description/esm.odesign'),
  menu: pick(
    'menu',
    'designer/src/main/java/hu/blackbelt/judo/meta/esm/designer/EsmContextMenuActionProvider.java'
  ),
  esmutils: pick('esmutils', 'model/src/main/java/hu/blackbelt/judo/meta/esm/runtime/EsmUtils.java'),
};

const missing = Object.entries(IN).filter(([, p]) => !p || !fs.existsSync(p));
if (missing.length) {
  console.error('error  cannot locate required input(s):');
  missing.forEach(([k, p]) => console.error('  --' + k.padEnd(9) + ' ' + (p || '(unresolved)')));
  console.error(
    ESM
      ? `\nresolved --esm-root = ${ESM}\npass the missing flag(s) explicitly, or fix --esm-root.`
      : '\nno --esm-root given, ESM_ROOT unset, and no judo-meta-esm found nearby.\nrun with --esm-root <path-to-judo-meta-esm>, or --help.'
  );
  process.exit(2);
}

const rules = [];
const add = (r) => rules.push(r);
// citations stay repo-relative so committed output is portable
const rel = (p) => (ESM && p.startsWith(ESM) ? p.slice(ESM.length + 1) : path.basename(p));

// ---------------------------------------------------------------- G : EVL gates
// constraint -> MUST (ERROR, gates completion) ; critique -> OPT (WARNING, advisory)
// Brace-aware: a rule body ends when its own block closes, so multi-line and nested
// check/message expressions survive (the naive line parser lost 7 of 240).
function extractEvl() {
  const walk = (d) =>
    fs
      .readdirSync(d, { withFileTypes: true })
      .flatMap((e) => (e.isDirectory() ? walk(path.join(d, e.name)) : [path.join(d, e.name)]));
  const files = walk(IN.evl).filter((f) => f.endsWith('.evl') && !/_import|plugin/.test(f));

  for (const f of files) {
    const lines = fs.readFileSync(f, 'utf8').split('\n');
    let ctx = null;
    let ctxGuard = null;
    let cur = null;
    let depth = 0;

    const flush = () => {
      if (cur) add(cur);
      cur = null;
    };

    lines.forEach((line, i) => {
      const c = line.match(/^\s*context\s+ESM!(\w+)/);
      if (c) {
        flush();
        ctx = c[1];
        ctxGuard = null;
        return;
      }
      if (!cur) {
        const cg = line.match(/^\tguard:\s*(.+)$/);
        if (cg) ctxGuard = cg[1].trim();
      }
      const r = line.match(/^\s*(constraint|critique)\s+(\w+)/);
      if (r) {
        flush();
        cur = {
          source: 'G',
          kind: r[1],
          severity: r[1] === 'constraint' ? 'ERROR' : 'WARNING',
          cardinality: r[1] === 'constraint' ? 'MUST' : 'OPT',
          type: ctx,
          name: r[2],
          subject: null,
          file: rel(f),
          line: i + 1,
          ctxGuard,
          guard: null,
          check: null,
          message: null,
        };
        depth = (line.match(/\{/g) || []).length - (line.match(/\}/g) || []).length;
        return;
      }
      if (!cur) return;

      const g = line.match(/^\s*guard:\s*(.+)$/);
      if (g && !cur.guard) cur.guard = g[1].trim();
      const ck = line.match(/^\s*check:\s*(.+)$/);
      if (ck && !cur.check) cur.check = ck[1].trim();
      else if (cur.check !== null && !cur.message && /^\s{8,}/.test(line) && line.trim())
        cur.check += ' ' + line.trim(); // continuation
      const m = line.match(/^\s*message:\s*(.+)$/);
      if (m && !cur.message) cur.message = m[1].trim();

      depth += (line.match(/\{/g) || []).length - (line.match(/\}/g) || []).length;
      if (depth <= 0) flush();
    });
    flush();
  }
}

// Normalise the model feature a gate actually tests, so A and G rules about the SAME
// feature merge into one rule with two citations (this is what makes dedup work).
const FEATURE_RE = /self\.(\w+)|\bis([A-Z]\w+)\(\)/g;
const PLUMBING = new Set([
  'satisfies',
  'defined',
  'undefined',
  'kindOf',
  'typeOf',
  'empty',
  'substringOf',
]);
function subjectOfCheck(expr) {
  if (!expr) return null;
  const feats = new Set();
  let m;
  FEATURE_RE.lastIndex = 0;
  while ((m = FEATURE_RE.exec(expr))) {
    const f = m[1] || (m[2] && m[2][0].toLowerCase() + m[2].slice(1));
    // `satisfies`, `isDefined()`, `isKindOf()` etc. are Epsilon/EVL plumbing, not model
    // features. `name`/`eContainer` ARE real subjects (the NamedElement rules test
    // exactly those); excluding them produced a null subject that wrongly merged 5
    // unrelated naming rules into one.
    if (f && !PLUMBING.has(f)) feats.add(f);
  }
  // isAggregation()/isComposition()/isAssociation() are predicates over relationKind
  if (feats.has('aggregation') || feats.has('composition') || feats.has('association')) {
    feats.delete('aggregation');
    feats.delete('composition');
    feats.delete('association');
    feats.add('relationKind');
  }
  // prefer a concrete feature over the generic containment probe
  const ordered = [...feats].sort((a, b) => (a === 'eContainer') - (b === 'eContainer'));
  return ordered[0] || null;
}

// ------------------------------------------------- E : ecore structural requirements
function extractEcore() {
  const lines = fs.readFileSync(IN.ecore, 'utf8').split('\n');
  let cls = null;
  lines.forEach((line, i) => {
    const c = line.match(/<eClassifiers[^>]*name="(\w+)"/);
    if (c) cls = c[1];
    if (!cls) return;
    const f = line.match(/<eStructuralFeatures[^>]*name="(\w+)"/);
    if (!f) return;
    // A feature block ends at its own '/>' or when the next feature/classifier starts.
    // A fixed 3-line window bled a neighbour's defaultValueLiteral onto this feature
    // (Access.getterExpression wrongly inherited accessType's default of ALL).
    let block = line;
    if (!/\/>\s*$/.test(line)) {
      for (let j = i + 1; j < Math.min(i + 8, lines.length); j++) {
        if (/<(eStructuralFeatures|eClassifiers|eOperations)/.test(lines[j])) break;
        block += ' ' + lines[j];
        if (/\/>\s*$/.test(lines[j])) break;
      }
    }
    const lower = block.match(/lowerBound="(\d+)"/);
    const def = block.match(/defaultValueLiteral="([^"]*)"/);
    if (lower && +lower[1] >= 1 && !def) {
      add({
        source: 'E',
        kind: 'requiredFeature',
        severity: 'ERROR',
        cardinality: 'MUST',
        type: cls,
        subject: f[1],
        field: f[1],
        containment: /containment="true"/.test(block),
        file: rel(IN.ecore),
        line: i + 1,
        message: `${cls}.${f[1]} is lowerBound=${lower[1]} with no default -> must be set`,
      });
    }
    if (def) {
      add({
        source: 'E',
        kind: 'defaultValue',
        severity: 'INFO',
        cardinality: 'DEFAULT',
        type: cls,
        subject: f[1],
        field: f[1],
        file: rel(IN.ecore),
        line: i + 1,
        message: `${cls}.${f[1]} defaults to ${def[1]}`,
      });
    }
  });
}

// ------------------------------------------ A : Designer affordances (odesign panels)
function extractPanels() {
  const lines = fs.readFileSync(IN.odesign, 'utf8').split('\n');
  let lastDomain = null;
  lines.forEach((line, i) => {
    const d = line.match(/domainClass="(\w+)::(\w+)"/);
    if (d) lastDomain = d[2];
    const n = line.match(/name="(\w+)::(\w+)::(\w+)"/);
    if (n)
      add({
        source: 'A',
        kind: 'panelField',
        severity: 'INFO',
        cardinality: 'FIELD',
        type: n[1],
        subject: n[3],
        group: n[2],
        field: n[3],
        domainClass: lastDomain,
        file: rel(IN.odesign),
        line: i + 1,
        message: `${n[1]} panel exposes field ${n[3]} (group ${n[2]})`,
      });
  });
}

// -------------- A : which enum literals a panel actually offers  <-- THE [41] BUG CLASS
// TWO sources, and the second is the important one:
//   (a) SetValue valueExpression  -> literals written by checkbox/toggle actions
//   (b) candidatesExpression      -> the ACTUAL dropdown option set
// (a) alone undercounts badly: it found only OperationType::STATIC, while (b) reveals
// the real set AND that ABSTRACT is offered only when `model.advanced` is true.
function extractEnumOptions() {
  const lines = fs.readFileSync(IN.odesign, 'utf8').split('\n');
  let ctxName = null;
  lines.forEach((line, i) => {
    const n = line.match(/name="(\w+)::(\w+)(?:::(\w+))?"/);
    if (n) ctxName = n[3] ? `${n[1]}::${n[3]}` : `${n[1]}::${n[2]}`;

    // (a) toggle-written literals
    const m = line.match(/valueExpression="aql:(\w+)::(\w+)::([A-Z_]+)"/);
    if (m)
      add({
        source: 'A',
        kind: 'enumOption',
        severity: 'INFO',
        cardinality: 'OPTION',
        origin: 'setValue',
        type: m[2],
        subject: m[3],
        pkg: m[1],
        value: m[3],
        panel: ctxName,
        file: rel(IN.odesign),
        line: i + 1,
        message: `Designer writes ${m[2]}::${m[3]}` + (ctxName ? ` via ${ctxName}` : ''),
      });

    // (b) the real dropdown option set
    const c = line.match(/candidatesExpression="aql:([\s\S]{0,800}?)"/);
    if (!c) return;
    const expr = c[1].replace(/\s+/g, ' ').trim();
    const lits = [...expr.matchAll(/(\w+)::(\w+)::([A-Z_][A-Z0-9_]*)/g)];
    const eLit = expr.match(/(\w+)::(\w+)\.eLiterals/);
    const conditional = /\bif\b/.test(expr) ? expr.match(/if\s+([^]*?)\s+then/)?.[1] : null;

    if (lits.length) {
      const seen = new Set();
      for (const l of lits) {
        const key = `${l[2]}::${l[3]}`;
        if (seen.has(key)) continue;
        seen.add(key);
        add({
          source: 'A',
          kind: 'enumOption',
          severity: 'INFO',
          cardinality: 'OPTION',
          origin: 'candidates',
          type: l[2],
          subject: l[3],
          pkg: l[1],
          value: l[3],
          panel: ctxName,
          conditional,
          file: rel(IN.odesign),
          line: i + 1,
          message:
            `Designer offers ${l[2]}::${l[3]}` +
            (ctxName ? ` in ${ctxName}` : '') +
            (conditional ? ` [ONLY WHEN ${conditional}]` : ''),
        });
      }
    } else if (eLit) {
      add({
        source: 'A',
        kind: 'enumOption',
        severity: 'INFO',
        cardinality: 'OPTION',
        origin: 'eLiterals',
        type: eLit[2],
        subject: '*',
        pkg: eLit[1],
        value: '*all literals*',
        panel: ctxName,
        file: rel(IN.odesign),
        line: i + 1,
        message: `Designer offers ALL literals of ${eLit[2]}` + (ctxName ? ` in ${ctxName}` : ''),
      });
    }
  });
}

// ------------------- A : candidate pickers = the legal reference targets for a field.
// Keyed by the nearest enclosing panel/field so 194 filters no longer collapse into 1.
function extractCandidates() {
  const lines = fs.readFileSync(IN.odesign, 'utf8').split('\n');
  let ctxName = null;
  let ctxDomain = null;
  lines.forEach((line, i) => {
    const n = line.match(/name="(\w+)::(\w+)(?:::(\w+))?"/);
    if (n) ctxName = n[3] ? `${n[1]}::${n[3]}` : `${n[1]}::${n[2]}`;
    const d = line.match(/domainClass="(\w+)::(\w+)"/);
    if (d) ctxDomain = d[2];
    const m = line.match(/candidatesExpression="aql:([\s\S]{0,600}?)"/);
    if (!m) return;
    const [t, s] = (ctxName || `${ctxDomain || 'unknown'}::?`).split('::');
    add({
      source: 'A',
      kind: 'candidateFilter',
      severity: 'INFO',
      cardinality: 'CANDIDATES',
      type: t,
      subject: s || 'candidates',
      domainClass: ctxDomain,
      file: rel(IN.odesign),
      line: i + 1,
      expr: m[1].replace(/\s+/g, ' ').trim(),
      message: `picker filter for ${ctxName || ctxDomain}: ${m[1].replace(/\s+/g, ' ').trim().slice(0, 160)}`,
    });
  });
}

// ------------------ A : New> menu = container x creatable child.
// Only real creation actions count: Delete*/Move*/Order*/Open* are NOT creatable children
// (the previous regex reported 5 bogus "DeleteVisualElement" children).
const NOT_CREATE = /^(Delete|Move|Order|Open|Show|Reveal|Refresh|Rename|Copy|Paste|Cut)/;
function extractNewMenu() {
  const lines = fs.readFileSync(IN.menu, 'utf8').split('\n');
  let fn = null;
  lines.forEach((line, i) => {
    const f = line.match(/private void add(\w+?)Actions?\s*\(/);
    if (f) fn = f[1];
    if (!fn) return;
    const a =
      line.match(/\badd(?:New)?(\w+?)(?:Action|Submenu)\s*\(/) ||
      line.match(/createAndReveal\w*\(\s*\w+\s*,\s*(\w+)/);
    if (!a) return;
    const child = a[1];
    if (!child || !/^[A-Z]/.test(child) || NOT_CREATE.test(child)) return;
    if (child === fn) return; // self-recursion of the dispatcher
    add({
      source: 'A',
      kind: 'newMenu',
      severity: 'INFO',
      cardinality: 'PLACEMENT',
      type: fn,
      subject: child,
      child,
      file: rel(IN.menu),
      line: i + 1,
      message: `${fn} New> offers ${child}`,
    });
  });
}

// ------------- F : factory auto-creation (=> the author must NOT be told to do it)
function extractFactory() {
  const lines = fs.readFileSync(IN.esmutils, 'utf8').split('\n');
  let fn = null;
  let fnLine = 0;
  lines.forEach((line, i) => {
    const f = line.match(/public static (?:\w[\w<>,.\[\] ]*?)\s+((?:create|add|fix|bind)\w+)\s*\(/);
    if (f) {
      fn = f[1];
      fnLine = i + 1;
    }
    if (!fn) return;
    const s = line.match(
      /\.set(\w+)\(|createInherited(\w+)|\w+Factory\.eINSTANCE\.create(\w+)/
    );
    if (!s) return;
    const what = s[1] || s[2] || s[3];
    add({
      source: 'F',
      kind: 'autoCreated',
      severity: 'INFO',
      cardinality: 'AUTO',
      type: fn,
      subject: what,
      field: what,
      file: rel(IN.esmutils),
      line: i + 1,
      declaredAt: fnLine,
      message: `${fn} auto-sets/creates ${what} -> suppress as a next-step`,
    });
  });
}

// --------------------------------------------------------------------------- merge
// Identity = (type, subject). A rule attested by both Designer and EVL becomes ONE
// rule with TWO citations, never two rules.
function merge() {
  const norm = (s) => (s == null ? '?' : String(s).toLowerCase());
  const merged = new Map();
  for (const r of rules) {
    const k = `${norm(r.type)}|${norm(r.subject)}`;
    if (!merged.has(k))
      merged.set(k, {
        type: r.type,
        subject: r.subject,
        sources: {},
        kinds: {},
        cardinality: r.cardinality,
        severity: r.severity,
        citations: [],
      });
    const m = merged.get(k);
    m.sources[r.source] = true;
    m.kinds[r.kind] = true;
    m.citations.push({
      source: r.source,
      kind: r.kind,
      file: r.file,
      line: r.line,
      name: r.name,
      msg: r.message,
    });
    const rank = { MUST: 3, OPT: 2 };
    if ((rank[r.cardinality] || 0) > (rank[m.cardinality] || 0)) {
      m.cardinality = r.cardinality;
      m.severity = r.severity;
    }
  }
  for (const m of merged.values()) {
    const s = Object.keys(m.sources).sort().join('');
    const hasA = s.includes('A');
    const hasG = s.includes('G');
    m.sourceSet = s;
    m.class = hasA && hasG
      ? 'A^G   gated AND unafforded (strongest)'
      : hasA && !hasG
        ? 'A-only  DESIGNER-ONLY -> CLI IS THE SOLE GUARDRAIL'
        : !hasA && hasG
          ? 'G-only  EVL-gated (constructible, then rejected)'
          : s === 'E'
            ? 'E   structural (ecore)'
            : s === 'F'
              ? 'F   auto-created (suppress next-step)'
              : s;
  }
  return [...merged.values()];
}

// ----------------------------------------------------------------------------- run
extractEvl();
// resolve the feature each gate tests, enabling A^G dedup
// Fall back to the rule's own name when no model feature can be derived, so distinct
// rules never collapse together on a null subject.
for (const r of rules)
  if (r.source === 'G' && !r.subject) r.subject = subjectOfCheck(r.check) || r.name;

extractEcore();
extractPanels();
extractEnumOptions();
extractCandidates();
extractNewMenu();
extractFactory();

const merged = merge();
const bySource = rules.reduce((a, r) => ((a[r.source] = (a[r.source] || 0) + 1), a), {});
const byKind = rules.reduce((a, r) => ((a[r.kind] = (a[r.kind] || 0) + 1), a), {});
const byClass = merged.reduce((a, m) => ((a[m.class] = (a[m.class] || 0) + 1), a), {});

const out = {
  generated: new Date().toISOString(),
  // inputs stay repo-relative and the absolute root is deliberately NOT recorded, so a
  // generated rules.json is byte-identical across checkouts and leaks no host paths.
  inputs: Object.fromEntries(Object.entries(IN).map(([k, v]) => [k, rel(v)])),
  esmRoot: ESM ? path.basename(ESM) : '(explicit paths)',
  sources: {
    A: 'Designer: esm.odesign panels/enum options/candidate pickers + New> context menu',
    G: 'EVL: constraint=ERROR/MUST, critique=WARNING/OPT',
    E: 'ecore: lowerBound / defaultValueLiteral',
    F: 'EsmUtils factories: auto-created => suppress next-step',
  },
  stats: { rawRules: rules.length, bySource, byKind, mergedRules: merged.length, byClass },
  rules,
  merged,
};

const dest = path.resolve(typeof args.out === 'string' ? args.out : path.join(process.cwd(), 'rules.json'));
fs.writeFileSync(dest, JSON.stringify(out, null, 2));

if (!args.quiet) {
  console.log('esm-root :', ESM || '(explicit paths)');
  console.log('RAW BY SOURCE:', JSON.stringify(bySource), '  total', rules.length);
  console.log('RAW BY KIND  :', JSON.stringify(byKind));
  console.log('MERGED       :', merged.length);
  console.log('\nBY ENFORCEMENT CLASS:');
  Object.entries(byClass)
    .sort((a, b) => b[1] - a[1])
    .forEach(([k, v]) => console.log('  ' + String(v).padStart(5) + '  ' + k));
  console.log('\nwrote ' + dest);
}
