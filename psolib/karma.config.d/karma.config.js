config.set({
    browserNoActivityTimeout: 30_000,
    // Some psolib tests keep the browser's event loop busy for several seconds, and CI runners
    // are often also compiling other modules. Karma's default 5 s ping timeout then reports a
    // lost browser even though the tests are still running.
    pingTimeout: 60_000,
    browserDisconnectTimeout: 60_000,
    client: {
        mocha: {
            timeout: 30_000
        }
    }
});
