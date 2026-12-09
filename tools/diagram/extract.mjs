import fs from 'node:fs';
import path from 'node:path';
import { execFileSync, spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const ROOT_DIR = path.resolve(__dirname, '..', '..');
const DOCS_DIR = path.join(ROOT_DIR, 'docs');
const OUTPUT_DIR = path.join(DOCS_DIR, 'diagrams');
const SRC_DIR = path.join(__dirname, 'src');
const MAPPING_FILE = path.join(__dirname, 'mapping.json');
const PUPPETEER_CONFIG_FILE = path.join(__dirname, 'puppeteer-config.json');

const SOURCE_FILES = [
  'docs/architecture.md',
  'docs/business-flows.md',
  'docs/database-design.md',
];

/**
 * 预设中文短名与论文推荐章节映射（文件名不超过 20 个汉字）
 * 新增代码块会自动走回退规则，不依赖手工维护
 */
const PRESET_META = {
  'docs/architecture.md#1': {
    shortName: '系统总体分层架构图',
    diagramType: '分层架构图',
    thesisSection: '第 4 章 4.1 节（系统总体架构设计）',
  },
  'docs/architecture.md#2': {
    shortName: '模块依赖与数据流向图',
    diagramType: '模块关系图',
    thesisSection: '第 4 章 4.2 节（功能模块划分设计）',
  },
  'docs/architecture.md#3': {
    shortName: '双层权限控制模型图',
    diagramType: '权限流程图',
    thesisSection: '第 4 章 4.3 节（RBAC 与数据范围设计）',
  },
  'docs/architecture.md#4': {
    shortName: '认证鉴权交互时序图',
    diagramType: '时序图',
    thesisSection: '第 4 章 4.3 节（JWT 认证鉴权设计）',
  },
  'docs/architecture.md#5': {
    shortName: '双端前端工程与路由守卫图',
    diagramType: '分层架构图',
    thesisSection: '第 4 章 4.1 节（双端前后端分离架构）',
  },
  'docs/architecture.md#6': {
    shortName: '核心业务闭环状态总览图',
    diagramType: '状态机',
    thesisSection: '第 3 章 3.2 节（核心业务流程分析）',
  },
  'docs/business-flows.md#1': {
    shortName: '端到端跨角色业务流程图',
    diagramType: '业务流程图',
    thesisSection: '第 3 章 3.2 节（服务预约至评价主流程）',
  },
  'docs/business-flows.md#2': {
    shortName: '订单全生命周期状态机图',
    diagramType: '状态机',
    thesisSection: '第 4 章 4.4 节（订单状态机与四表协同）',
  },
  'docs/business-flows.md#3': {
    shortName: '闭环关键节点交互时序图',
    diagramType: '时序图',
    thesisSection: '第 4 章 4.4 节（派单与履约交互设计）',
  },
  'docs/business-flows.md#4': {
    shortName: '需求侧档案评估流程图',
    diagramType: '业务流程图',
    thesisSection: '第 3 章 3.2 节（老人档案与需求评估）',
  },
  'docs/business-flows.md#5': {
    shortName: '供给侧服务与排班流程图',
    diagramType: '业务流程图',
    thesisSection: '第 3 章 3.2 节（服务人员与排班管理）',
  },
  'docs/business-flows.md#6': {
    shortName: '应急处置闭环流程图',
    diagramType: '业务流程图',
    thesisSection: '第 3 章 3.2 节（紧急求助与应急处置）',
  },
  'docs/business-flows.md#7': {
    shortName: '数据统计与运营分析链路图',
    diagramType: '流程图',
    thesisSection: '第 4 章 4.5 节（运营看板与统计分析）',
  },
  'docs/database-design.md#1': {
    shortName: '完整数据库ER图',
    diagramType: 'ER 图',
    thesisSection: '第 4 章 4.6 节（数据库概念与逻辑设计）',
  },
};

function formatLocalDateTime(date) {
  const pad = (n) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
}

function getGitShortCommit() {
  try {
    return execFileSync('git', ['rev-parse', '--short', 'HEAD'], {
      cwd: ROOT_DIR,
      encoding: 'utf8',
    }).trim();
  } catch {
    return 'unknown';
  }
}

function detectDiagramType(mermaidCode) {
  const firstLine = mermaidCode
    .split(/\r?\n/)
    .map((line) => line.trim())
    .find((line) => line && !line.startsWith('%%'));
  if (!firstLine) return '流程图';
  if (/^erDiagram\b/i.test(firstLine)) return 'ER 图';
  if (/^sequenceDiagram\b/i.test(firstLine)) return '时序图';
  if (/^stateDiagram/i.test(firstLine)) return '状态机';
  if (/^classDiagram\b/i.test(firstLine)) return '类图';
  if (/^(flowchart|graph)\b/i.test(firstLine)) return '流程图';
  return '流程图';
}

function sanitizeHeadingToShortName(heading) {
  const cleaned = heading
    .replace(/^#{2,3}\s+/, '')
    .replace(/^\d+(?:\.\d+)*\.?\s*/, '')
    .replace(/[（(][^）)]*[）)]/g, '')
    .replace(/[\\/:*?"<>|\s：:+]/g, '')
    .trim();
  return cleaned.slice(0, 18) || '系统架构图';
}

function resolveBrowserExecutable() {
  const candidates = [
    process.env.PUPPETEER_EXECUTABLE_PATH,
    'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe',
    'C:\\Program Files (x86)\\Google\\Chrome\\Application\\chrome.exe',
    'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe',
    'C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe',
  ].filter(Boolean);

  for (const candidate of candidates) {
    if (fs.existsSync(candidate)) {
      return candidate;
    }
  }
  return null;
}

function resolveMmdcCliPath() {
  const cliJs = path.join(__dirname, 'node_modules', '@mermaid-js', 'mermaid-cli', 'src', 'cli.js');
  if (fs.existsSync(cliJs)) return cliJs;
  const distCli = path.join(__dirname, 'node_modules', '@mermaid-js', 'mermaid-cli', 'dist', 'cli.js');
  if (fs.existsSync(distCli)) return distCli;
  throw new Error('未找到 @mermaid-js/mermaid-cli，请先在 tools/diagram 下执行 npm install');
}

function extractBlocksFromFile(relFilePath) {
  const absPath = path.join(ROOT_DIR, relFilePath);
  const content = fs.readFileSync(absPath, 'utf8');
  const lines = content.split(/\r?\n/);

  let currentHeading = '';
  let inMermaid = false;
  let buffer = [];
  let blockIndex = 0;
  const blocks = [];

  for (const line of lines) {
    if (!inMermaid) {
      if (/^#{2,3}\s+/.test(line)) {
        currentHeading = line.replace(/^#{2,3}\s+/, '').trim();
      } else if (/^```mermaid\s*$/i.test(line.trim())) {
        inMermaid = true;
        buffer = [];
      }
    } else if (/^```\s*$/.test(line.trim())) {
      blockIndex += 1;
      blocks.push({
        sourceFile: relFilePath,
        blockIndex,
        heading: currentHeading || `未命名章节-${blockIndex}`,
        code: buffer.join('\n').trim() + '\n',
      });
      inMermaid = false;
      buffer = [];
    } else {
      buffer.push(line);
    }
  }

  return blocks;
}

function readPngDimensions(pngPath) {
  const buf = fs.readFileSync(pngPath);
  if (buf.length < 24 || buf.toString('hex', 0, 8) !== '89504e470d0a1a0a') {
    return { width: 0, height: 0, bytes: buf.length };
  }
  return {
    width: buf.readUInt32BE(16),
    height: buf.readUInt32BE(20),
    bytes: buf.length,
  };
}

function main() {
  fs.mkdirSync(SRC_DIR, { recursive: true });
  fs.mkdirSync(OUTPUT_DIR, { recursive: true });

  // 1. 重跑前清空中间 mmd 与输出目录中的历史 PNG（保留 INDEX.md，后续重写）
  for (const file of fs.readdirSync(SRC_DIR)) {
    if (file.endsWith('.mmd')) {
      fs.unlinkSync(path.join(SRC_DIR, file));
    }
  }
  for (const file of fs.readdirSync(OUTPUT_DIR)) {
    if (file.toLowerCase().endsWith('.png')) {
      fs.unlinkSync(path.join(OUTPUT_DIR, file));
    }
  }

  // 2. 自动确认本机 Chrome/Edge 并同步写入 puppeteer-config.json
  const browserExec = resolveBrowserExecutable();
  if (browserExec) {
    const cfg = {
      executablePath: browserExec,
      args: ['--no-sandbox', '--disable-setuid-sandbox'],
    };
    fs.writeFileSync(PUPPETEER_CONFIG_FILE, JSON.stringify(cfg, null, 2) + '\n', 'utf8');
  }

  const mmdcCli = resolveMmdcCliPath();

  // 3. 提取 3 份文档中的全部 Mermaid 代码块
  const allBlocks = [];
  const sourceMtimes = [];
  for (const relPath of SOURCE_FILES) {
    const stat = fs.statSync(path.join(ROOT_DIR, relPath));
    sourceMtimes.push({
      file: relPath,
      mtime: formatLocalDateTime(stat.mtime),
    });
    allBlocks.push(...extractBlocksFromFile(relPath));
  }

  const mapping = [];
  const failures = [];
  let globalSeq = 0;

  for (const block of allBlocks) {
    globalSeq += 1;
    const seqStr = String(globalSeq).padStart(2, '0');
    const stem = path.basename(block.sourceFile, '.md');
    const blockSeqStr = String(block.blockIndex).padStart(2, '0');
    const key = `${block.sourceFile}#${block.blockIndex}`;
    const preset = PRESET_META[key];

    const detectedType = detectDiagramType(block.code);
    const shortName = preset?.shortName || sanitizeHeadingToShortName(block.heading);
    const diagramType = preset?.diagramType || detectedType;
    const thesisSection = preset?.thesisSection || '第 4 章（系统设计与实现）';
    const isErDiagram = detectedType === 'ER 图' || /^erDiagram\b/im.test(block.code);
    const width = isErDiagram ? 2400 : 1600;

    const mmdFileName = `${stem}-${blockSeqStr}.mmd`;
    const tempPngName = `${stem}-${blockSeqStr}.png`;
    const finalPngName = `${seqStr}-${shortName}.png`;

    const mmdAbsPath = path.join(SRC_DIR, mmdFileName);
    const tempPngAbsPath = path.join(OUTPUT_DIR, tempPngName);
    const finalPngAbsPath = path.join(OUTPUT_DIR, finalPngName);

    fs.writeFileSync(mmdAbsPath, block.code, 'utf8');

    const record = {
      seq: globalSeq,
      sourceFile: block.sourceFile,
      blockIndex: block.blockIndex,
      heading: block.heading,
      diagramType,
      thesisSection,
      width,
      mmdFile: `tools/diagram/src/${mmdFileName}`,
      tempFileName: tempPngName,
      exportFileName: finalPngName,
      status: 'pending',
    };

    const args = [
      mmdcCli,
      '-i', mmdAbsPath,
      '-o', tempPngAbsPath,
      '-b', 'white',
      '-w', String(width),
    ];
    if (fs.existsSync(PUPPETEER_CONFIG_FILE)) {
      args.push('-p', PUPPETEER_CONFIG_FILE);
    }

    const res = spawnSync(process.execPath, args, {
      cwd: __dirname,
      encoding: 'utf8',
      env: {
        ...process.env,
        ...(browserExec ? { PUPPETEER_EXECUTABLE_PATH: browserExec } : {}),
      },
      timeout: 120000,
    });

    if (res.status !== 0 || !fs.existsSync(tempPngAbsPath)) {
      const errSummary = (res.stderr || res.stdout || `exit code ${res.status}`).trim().slice(0, 500);
      record.status = 'failed';
      record.error = errSummary;
      failures.push({
        sourceFile: block.sourceFile,
        blockIndex: block.blockIndex,
        heading: block.heading,
        error: errSummary,
      });
      console.error(`[FAIL] ${key} (${block.heading}): ${errSummary}`);
    } else {
      fs.renameSync(tempPngAbsPath, finalPngAbsPath);
      const dims = readPngDimensions(finalPngAbsPath);
      record.status = 'ok';
      record.pixelWidth = dims.width;
      record.pixelHeight = dims.height;
      record.fileBytes = dims.bytes;
      console.log(`[OK]   ${finalPngName} (${dims.width}x${dims.height}, ${(dims.bytes / 1024).toFixed(1)} KB)`);
    }

    mapping.push(record);
  }

  // 4. 写出映射表 tools/diagram/mapping.json
  fs.writeFileSync(MAPPING_FILE, JSON.stringify(mapping, null, 2) + '\n', 'utf8');

  // 5. 生成 docs/diagrams/INDEX.md
  const commitHash = getGitShortCommit();
  const convertDate = formatLocalDateTime(new Date());
  const okItems = mapping.filter((item) => item.status === 'ok');

  const lines = [
    '# 系统设计图表索引（Mermaid 自动导出 PNG）',
    '',
    `- **转换日期**：\`${convertDate}\``,
    `- **Git 提交号**：\`${commitHash}\``,
    `- **渲染参数**：白底不透明（\`-b white\`），普通图宽度 \`1600px\`，ER 图宽度 \`2400px\``,
    `- **成功 / 总计**：\`${okItems.length} / ${mapping.length}\``,
    '- **源文档最后修改时间**：',
    ...sourceMtimes.map((s) => `  - \`${s.file}\`：\`${s.mtime}\``),
    '',
    '> **同步说明**：所有图片均由 `tools/diagram/extract.mjs` 从 `docs/` 源 Markdown 文件自动渲染生成。若后续修改了 `architecture.md`、`business-flows.md` 或 `database-design.md`，请直接重跑 `cd tools/diagram && npm run render` 覆盖更新，切勿手工修图。',
    '',
    '| 文件名 | 来源文档与章节 | 图类型 | 建议插入论文章节 |',
    '|---|---|---|---|',
    ...okItems.map(
      (item) =>
        `| \`${item.exportFileName}\` | \`${item.sourceFile}\` · ${item.heading} | ${item.diagramType} | ${item.thesisSection} |`
    ),
    '',
  ];

  if (failures.length > 0) {
    lines.push('## 转换失败清单（未修改原 Markdown）', '');
    lines.push('| 源文件 | 块序号 | 所属章节 | 报错摘要 |');
    lines.push('|---|---|---|---|');
    for (const f of failures) {
      lines.push(`| \`${f.sourceFile}\` | ${f.blockIndex} | ${f.heading} | ${f.error.replace(/\r?\n/g, ' ')} |`);
    }
    lines.push('');
  }

  fs.writeFileSync(path.join(OUTPUT_DIR, 'INDEX.md'), lines.join('\n'), 'utf8');

  console.log(`\nDone: ${okItems.length}/${mapping.length} diagrams rendered. Failures: ${failures.length}. Commit: ${commitHash}`);
  if (failures.length > 0) {
    process.exitCode = 1;
  }
}

main();
