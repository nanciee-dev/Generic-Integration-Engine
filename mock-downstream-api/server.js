const http = require('http');

const server = http.createServer((req, res) => {
  let body = '';
  req.on('data', chunk => (body += chunk));
  req.on('end', () => {
    console.log(`[mock-downstream-api] ${req.method} ${req.url}`);
    console.log(`[mock-downstream-api] body: ${body}`);

    // Simulate occasional transient failure so the retry mechanism has
    // something real to demonstrate. ~10% of requests return 503.
    if (Math.random() < 0.1) {
      res.writeHead(503, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ error: 'Simulated transient downstream failure' }));
      return;
    }

    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ received: true, echoedBody: JSON.parse(body || '{}') }));
  });
});

const PORT = 9000;
server.listen(PORT, () => {
  console.log(`Mock downstream API listening on port ${PORT}`);
});
