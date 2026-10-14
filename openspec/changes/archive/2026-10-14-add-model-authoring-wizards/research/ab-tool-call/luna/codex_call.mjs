import fs from 'node:fs';
import { completeSimple } from '/Users/bmiller/.nvm/versions/node/v26.9.0/lib/node_modules/@earendil-works/pi-coding-agent/node_modules/@earendil-works/pi-ai/dist/compat.js';

const req = JSON.parse(fs.readFileSync(0, 'utf8'));
const auth = JSON.parse(fs.readFileSync(`${process.env.HOME}/.pi/agent/auth.json`, 'utf8'))['openai-codex'];
const now = Date.now();
const usage0 = {input:0,output:0,cacheRead:0,cacheWrite:0,totalTokens:0,cost:{input:0,output:0,cacheRead:0,cacheWrite:0,total:0}};
const messages = [];
let systemPrompt = '';
for (const m of req.messages) {
  if (m.role === 'system') { systemPrompt = m.content; continue; }
  if (m.role === 'user') messages.push({role:'user', content:m.content, timestamp:now});
  else if (m.role === 'assistant') {
    const content = [];
    if (m.content) content.push({type:'text', text:m.content});
    for (const tc of m.tool_calls || []) content.push({type:'toolCall', id:tc.id, name:tc.function.name, arguments:JSON.parse(tc.function.arguments || '{}')});
    messages.push({role:'assistant', content, api:'openai-codex-responses', provider:'openai-codex', model:req.model, usage:usage0, stopReason:(m.tool_calls||[]).length?'toolUse':'stop', timestamp:now});
  } else if (m.role === 'tool') {
    const prior = [...messages].reverse().find(x => x.role === 'assistant');
    const call = prior?.content.find(x => x.type === 'toolCall' && x.id === m.tool_call_id);
    messages.push({role:'toolResult', toolCallId:m.tool_call_id, toolName:call?.name || 'tool', content:[{type:'text',text:m.content}], isError:false, timestamp:now});
  }
}
const model = {id:req.model, name:req.model, api:'openai-codex-responses', provider:'openai-codex', baseUrl:'https://chatgpt.com/backend-api',
  input:['text','image'], cost:{input:0.2,output:1.2,cacheRead:0.02,cacheWrite:0.25}, reasoning:true, contextWindow:272000, maxTokens:128000};
const context = {systemPrompt, messages, tools:[{name:req.tool.name, description:req.tool.description, parameters:req.tool.parameters}]};
try {
  const out = await completeSimple(model, context, {apiKey:auth.access, transport:'sse', thinkingLevel:'off', maxRetries:2, timeoutMs:240000});
  const text = out.content.filter(x=>x.type==='text').map(x=>x.text).join('');
  const calls = out.content.filter(x=>x.type==='toolCall').map(x=>({id:x.id,type:'function',function:{name:x.name,arguments:JSON.stringify(x.arguments)}}));
  const msg = {role:'assistant',content:text}; if (calls.length) msg.tool_calls=calls;
  process.stdout.write(JSON.stringify({choices:[{message:msg}],usage:{completion_tokens:out.usage.output}}));
} catch (e) {
  process.stderr.write(String(e?.stack || e)); process.exit(1);
}
