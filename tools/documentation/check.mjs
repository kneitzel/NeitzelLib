import {glob, readFile, stat} from 'node:fs/promises';
import {basename, join, relative, resolve} from 'node:path';
import {fileURLToPath, pathToFileURL} from 'node:url';
import GithubSlugger from 'github-slugger';
import {JSDOM} from 'jsdom';
import {fromMarkdown} from 'mdast-util-from-markdown';

const handbook = fileURLToPath(new URL('../../docs/', import.meta.url));
const root = resolve(process.argv[2] ?? handbook);
globalThis.window = new JSDOM('').window;
globalThis.document = window.document;
const {default: mermaid} = await import('mermaid');
mermaid.initialize({startOnLoad: false});

/** Yields every Markdown node in source order. */
function* nodes(node) {
    yield node;
    for (const child of node.children ?? []) {
        yield* nodes(child);
    }
}

/** Collects the visible text of a Markdown heading for its generated anchor. */
function headingText(node) {
    return node.children?.map(headingText).join('') ?? node.value ?? node.alt ?? '';
}

/** Checks a local Markdown link and its heading fragment, when present. */
async function checkLink(file, url) {
    const target = new URL(url, pathToFileURL(file));
    if (target.protocol !== 'file:' || url.startsWith('//')) {
        return;
    }
    let path = fileURLToPath(target);
    if ((await stat(path)).isDirectory()) {
        path = join(path, 'README.md');
        await stat(path);
    }
    if (target.hash && path.endsWith('.md')) {
        const slugger = new GithubSlugger();
        const headings = [...nodes(fromMarkdown(await readFile(path, 'utf8')))]
            .filter(node => node.type === 'heading')
            .map(node => slugger.slug(headingText(node)));
        if (!headings.includes(decodeURIComponent(target.hash.slice(1)))) {
            throw new Error(`Heading ${target.hash} does not exist in ${basename(path)}`);
        }
    }
}

let pages = 0;
let diagrams = 0;
const errors = [];
for await (const name of glob('**/*.md', {cwd: root, exclude: ['tools/**']})) {
    const file = join(root, name);
    pages++;
    for (const node of nodes(fromMarkdown(await readFile(file, 'utf8')))) {
        try {
            if (node.type === 'code' && node.lang === 'mermaid') {
                await mermaid.parse(node.value);
                diagrams++;
            } else if (['link', 'definition', 'image'].includes(node.type)) {
                await checkLink(file, node.url);
            }
        } catch (error) {
            errors.push(`${relative(root, file)}:${node.position.start.line}: ${error.message}`);
        }
    }
}
if (pages === 0) {
    errors.push('No Markdown pages found.');
}
if (errors.length) {
    console.error(errors.join('\n'));
    process.exitCode = 1;
} else {
    console.log(`Checked ${pages} Markdown pages and ${diagrams} Mermaid diagrams.`);
}
