// Serves a local quest library to the browser tests, for the optional slow editor-layer corpus
// round trip (QuestCorpusEditorRoundTripTests). Only active when PSO_QUEST_LIBRARY names a
// directory; otherwise nothing is registered and the test skips itself (its index request 404s).
//
//   GET /__pso_corpus__/index.json        sorted JSON array of .qst paths relative to the library
//   GET /__pso_corpus__/file?path=<rel>   the file's bytes
//
// PSO_QUEST_LIBRARY_FILTER (optional, JS regular expression) restricts the index to matching paths.
//
//   GET /__pso_corpus__/progress?line=<s> appends the line to the file named by the optional
//                                         PSO_QUEST_LIBRARY_PROGRESS (404 when unset)
//
// The progress file is the only reliable record of a long run: the browser output of a big run is
// too large for Gradle's test-output parser, and a stalled quest only shows up as the last line.
const corpusRoot = process.env.PSO_QUEST_LIBRARY;
const progressFile = process.env.PSO_QUEST_LIBRARY_PROGRESS;

if (corpusRoot) {
    const fs = require('fs');
    const path = require('path');

    if (!fs.statSync(corpusRoot, { throwIfNoEntry: false })?.isDirectory()) {
        throw new Error('PSO_QUEST_LIBRARY is set but is not a directory: ' + corpusRoot);
    }

    const filter = process.env.PSO_QUEST_LIBRARY_FILTER
        ? new RegExp(process.env.PSO_QUEST_LIBRARY_FILTER)
        : null;

    function listQst(dir, rel, out) {
        for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
            const childRel = rel ? rel + '/' + entry.name : entry.name;
            if (entry.isDirectory()) {
                listQst(path.join(dir, entry.name), childRel, out);
            } else if (entry.isFile() && entry.name.toLowerCase().endsWith('.qst')) {
                if (!filter || filter.test(childRel)) out.push(childRel);
            }
        }
        return out;
    }

    // Libraries in cloud-synced folders (e.g. iCloud) can hold not-yet-downloaded placeholders that
    // make Node's own read fail with EAGAIN; `cat` waits for the download instead. Reads are
    // asynchronous so that a slow download cannot stall Karma's own socket handling.
    async function readFile(full) {
        // A placeholder that never downloads must not hang the whole run: give up after 15 s.
        const timeout = new Promise((_, reject) =>
            setTimeout(() => reject(new Error('timed out')), 15000));
        try {
            return await Promise.race([fs.promises.readFile(full), timeout]);
        } catch (e) {
            if (String(e).includes('timed out')) throw e;
            return await new Promise((resolve, reject) => {
                require('child_process').execFile(
                    'cat', [full], { encoding: 'buffer', maxBuffer: 1 << 30, timeout: 15000 },
                    (err, stdout) => (err ? reject(err) : resolve(stdout)),
                );
            });
        }
    }

    function corpusMiddleware() {
        let index = null;

        return async function (request, response, next) {
            const url = new URL(request.originalUrl, 'http://localhost');

            if (url.pathname === '/__pso_corpus__/index.json') {
                index = index || listQst(corpusRoot, '', []).sort();
                response.setHeader('Content-Type', 'application/json');
                response.writeHead(200);
                response.end(JSON.stringify(index));
            } else if (url.pathname === '/__pso_corpus__/progress') {
                if (!progressFile) {
                    response.writeHead(404);
                    response.end();
                    return;
                }
                // One line per request: strip newlines and cap the length.
                const line = (url.searchParams.get('line') || '').replace(/[\r\n]+/g, ' ').slice(0, 1000);
                try {
                    fs.appendFileSync(progressFile, line + '\n');
                    response.writeHead(200);
                } catch (e) {
                    console.error('pso-quest-corpus: cannot write progress: ' + e);
                    response.writeHead(500);
                }
                response.end();
            } else if (url.pathname === '/__pso_corpus__/file') {
                const rel = url.searchParams.get('path') || '';
                const full = path.resolve(corpusRoot, rel);
                // Only .qst files, and never anything outside the library root; symlinks are
                // resolved first so that one cannot lead out of it.
                let real = null;
                try {
                    real = fs.realpathSync(full);
                } catch (e) {
                    // Missing file.
                }
                if (
                    real === null ||
                    !real.toLowerCase().endsWith('.qst') ||
                    !real.startsWith(fs.realpathSync(corpusRoot) + path.sep)
                ) {
                    response.writeHead(404);
                    response.end();
                    return;
                }
                try {
                    const content = await readFile(real);
                    response.setHeader('Content-Type', 'application/octet-stream');
                    response.writeHead(200);
                    response.end(content);
                } catch (e) {
                    console.error('pso-quest-corpus: cannot read ' + rel + ': ' + e);
                    response.writeHead(500);
                    response.end();
                }
            } else {
                next();
            }
        };
    }

    config.plugins.push({ 'middleware:pso-corpus': ['factory', corpusMiddleware] });
    config.middleware = config.middleware || [];
    config.middleware.push('pso-corpus');

    // The whole library is processed by one long-running test.
    config.client = config.client || {};
    config.client.mocha = Object.assign({}, config.client.mocha, { timeout: 6 * 60 * 60 * 1000 });
    config.browserNoActivityTimeout = 6 * 60 * 60 * 1000;
    // The test occupies the browser's event loop for long stretches while it parses a big quest,
    // which must not be mistaken for a lost connection.
    config.pingTimeout = 10 * 60 * 1000;
    config.browserDisconnectTimeout = 10 * 60 * 1000;
    config.browserDisconnectTolerance = 3;
}
