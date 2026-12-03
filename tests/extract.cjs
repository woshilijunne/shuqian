// 从 CheckinScripts.java 中原样还原注入用的 JS 字符串
// 处理 "字面量" + resultVariable + "字面量" + JSONObject.quote(arg) + ... 的拼接
const fs = require('fs');

function javaUnescape(s) {
  let out = '';
  for (let i = 0; i < s.length; i++) {
    const c = s[i];
    if (c !== '\\') { out += c; continue; }
    const n = s[++i];
    switch (n) {
      case 'n': out += '\n'; break;
      case 't': out += '\t'; break;
      case 'r': out += '\r'; break;
      case 'b': out += '\b'; break;
      case 'f': out += '\f'; break;
      case '"': out += '"'; break;
      case "'": out += "'"; break;
      case '\\': out += '\\'; break;
      case 'u': out += String.fromCharCode(parseInt(s.substr(i + 1, 4), 16)); i += 4; break;
      default: out += n;
    }
  }
  return out;
}

// 把 return 表达式切成 token: {type:'lit'|'var'|'call', value}
function tokenize(expr) {
  const tokens = [];
  let i = 0;
  while (i < expr.length) {
    const c = expr[i];
    if (c === '"') {
      let j = i + 1, raw = '';
      while (j < expr.length) {
        if (expr[j] === '\\') { raw += expr[j] + expr[j + 1]; j += 2; continue; }
        if (expr[j] === '"') break;
        raw += expr[j]; j++;
      }
      tokens.push({ type: 'lit', value: javaUnescape(raw) });
      i = j + 1;
    } else if (c === '+') {
      i++;
    } else if (c === ';') {
      break;
    } else if (c === ' ' || c === '\n' || c === '\r') {
      i++;
    } else {
      // 读取一个标识符或调用
      let j = i, depth = 0, buf = '';
      while (j < expr.length) {
        const ch = expr[j];
        if (ch === '(') { depth++; buf += ch; j++; continue; }
        if (ch === ')') { depth--; buf += ch; j++; if (depth === 0) break; continue; }
        if (depth === 0 && (ch === '+' || ch === ';')) break;
        buf += ch; j++;
      }
      const t = buf.trim();
      if (t === 'resultVariable' || t === 'output') tokens.push({ type: 'var' });
      else if (/^JSONObject\.quote\(/.test(t)) tokens.push({ type: 'call', value: t });
      else if (t) tokens.push({ type: 'unknown', value: t });
      i = j;
    }
  }
  return tokens;
}

function extract(file) {
  const src = fs.readFileSync(file, 'utf8')
    .replace(/^\s*\/\/.*$/gm, '')      // 去掉整行注释，避免混进拼接表达式
    .replace(/\/\*[\s\S]*?\*\//g, ''); // 去掉块注释

  // 先解析 static final String 常量（拼接式），供方法体里的标识符引用展开。
  // 注意：常量之间可能互相引用（如 IS_ALREADY 引用 ALREADY_RE），
  // 所以先收集 token，再做依赖展开，否则后声明的常量会展开成空串。
  const constTokens = {};
  const constRe = /static final String (\w+)\s*=\s*([\s\S]*?);\s*\n/g;
  let c;
  while ((c = constRe.exec(src)) !== null) {
    const [, name, expr] = c;
    constTokens[name] = tokenize(expr);
  }
  const consts = {};
  // 迭代展开：每轮把能解析出值的标识符替换掉，直到没有新进展
  for (let round = 0; round < 8; round++) {
    let progressed = false;
    for (const [name, tokens] of Object.entries(constTokens)) {
      if (consts[name] !== undefined) continue;
      let unresolved = false;
      const parts = tokens.map(t => {
        if (t.type === 'lit') return t.value;
        if (t.type === 'unknown') {
          if (consts[t.value] !== undefined) { progressed = true; return consts[t.value]; }
          unresolved = true;
          return '';
        }
        return '';
      });
      if (!unresolved) { consts[name] = parts.join(''); progressed = true; }
    }
    if (!progressed) break;
  }

  const out = {};
  const methodRe = /static String (\w+)\(String resultVariable([^)]*)\)\s*\{([\s\S]*?)\n    \}/g;
  let m;
  while ((m = methodRe.exec(src)) !== null) {
    const [, name, params, body] = m;
    const retStart = body.indexOf('return ');
    const expr = body.slice(retStart + 7);
    const tokens = tokenize(expr);
    let argIdx = 0;
    const js = tokens.map(t => {
      if (t.type === 'lit') return t.value;
      if (t.type === 'var') return '__VAR__';
      if (t.type === 'call') return '__ARG' + (argIdx++) + '__';
      if (t.type === 'unknown' && consts[t.value] !== undefined) return consts[t.value];
      return '';
    }).join('');
    out[name] = { js, params: (params || '').trim() };
  }
  return out;
}

module.exports = { extract, javaUnescape, tokenize };

if (require.main === module) {
  const s = extract(process.argv[2]);
  for (const k of Object.keys(s)) console.log(k, '=>', s[k].js.length, 'chars');
}
