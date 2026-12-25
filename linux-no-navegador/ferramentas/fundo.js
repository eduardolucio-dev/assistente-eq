// uso: node fundo.js saida.png
const {chromium} = require('playwright');
(async () => {
  const b = await chromium.launch(), p = await b.newPage({viewport: {width: 1024, height: 768}});
  await p.goto('file://' + __dirname + '/fundo.html');
  await p.screenshot({path: process.argv[2]}); await b.close();
})();
