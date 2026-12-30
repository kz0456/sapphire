import { build } from 'vite';
import vue from '@vitejs/plugin-vue';
import { cp, mkdir, readFile as read_file, writeFile as write_file } from 'node:fs/promises';
import { fileURLToPath as file_url_to_path } from 'node:url';
import path from 'node:path';

const root = file_url_to_path(new URL('../', import.meta.url));
await build({
  configFile: false,
  root: path.join(root, 'renderer'),
  base: './',
  plugins: [vue()],
  build: {
    outDir: path.join(root, 'dist/ui'),
    emptyOutDir: true,
    // No source map in what ships: it would hand out the renderer's original source.
    sourcemap: false
  }
});
await mkdir(path.join(root, 'dist/main'), {
  recursive: true
});
await cp(path.join(root, 'src/main'), path.join(root, 'dist/main'), {
  recursive: true
});
await cp(path.join(root, 'assets'), path.join(root, 'dist/assets'), {
  recursive: true
});
const licenses = path.join(root, 'dist/licenses');
await mkdir(licenses, { recursive: true });
for (const dependency of ['vue', 'vue-router']) {
  await cp(path.join(root, 'node_modules', dependency, 'LICENSE'), path.join(licenses, dependency + '.txt'));
}
const {
  name,
  productName: product_name,
  version,
  description,
  private: is_private
} = JSON.parse(await read_file(path.join(root, 'package.json')));
await write_file(
  path.join(root, 'dist/package.json'),
  JSON.stringify(
    {
      name,
      productName: product_name,
      version,
      description,
      private: is_private,
      main: 'main/main.cjs'
    },
    null,
    2
  ) + '\n'
);
console.log('built renderer and Electron source; no application or client started');
