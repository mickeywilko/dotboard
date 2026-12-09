import { handle, type Env } from "./proxy";

// Entry module: Workers only allow handlers as exports here; the logic lives in proxy.ts.
export default {
  async fetch(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
    return handle(request, env, {
      fetch: (input, init) => fetch(input, init),
      cache: caches.default,
      waitUntil: (p) => ctx.waitUntil(p),
    });
  },
} satisfies ExportedHandler<Env>;
