import { useState, type ReactNode } from 'react';
import ReactMarkdown from 'react-markdown';
import remarkGfm from 'remark-gfm';
import rehypeSanitize from 'rehype-sanitize';
import { Check, Copy, ExternalLink } from 'lucide-react';

interface RichMarkdownProps {
  content: string;
  className?: string;
}

interface EmbedInfo {
  provider: 'YouTube' | 'Loom' | 'Figma';
  embedUrl: string;
  originalUrl: string;
}

function parseEmbedUrl(rawUrl: string): EmbedInfo | null {
  try {
    const parsed = new URL(rawUrl.trim());
    const host = parsed.hostname.toLowerCase();

    if (host === 'www.youtube.com' || host === 'youtube.com') {
      const videoId = parsed.searchParams.get('v');
      if (videoId && /^[a-zA-Z0-9_-]{6,20}$/.test(videoId)) {
        return {
          provider: 'YouTube',
          embedUrl: `https://www.youtube-nocookie.com/embed/${videoId}`,
          originalUrl: rawUrl,
        };
      }
    }
    if (host === 'youtu.be') {
      const videoId = parsed.pathname.slice(1).split('/')[0];
      if (videoId && /^[a-zA-Z0-9_-]{6,20}$/.test(videoId)) {
        return {
          provider: 'YouTube',
          embedUrl: `https://www.youtube-nocookie.com/embed/${videoId}`,
          originalUrl: rawUrl,
        };
      }
    }
    if (host === 'www.loom.com' || host === 'loom.com') {
      const match = parsed.pathname.match(/^\/share\/([a-zA-Z0-9]+)/);
      if (match) {
        return {
          provider: 'Loom',
          embedUrl: `https://www.loom.com/embed/${match[1]}`,
          originalUrl: rawUrl,
        };
      }
    }
    if (host === 'www.figma.com' || host === 'figma.com') {
      if (parsed.pathname.startsWith('/file/') || parsed.pathname.startsWith('/design/') || parsed.pathname.startsWith('/proto/')) {
        return {
          provider: 'Figma',
          embedUrl: `https://www.figma.com/embed?embed_host=share&url=${encodeURIComponent(rawUrl)}`,
          originalUrl: rawUrl,
        };
      }
    }
  } catch {
    return null;
  }
  return null;
}

function extractStandaloneEmbeds(content: string): EmbedInfo[] {
  const seen = new Set<string>();
  const results: EmbedInfo[] = [];
  const urlRegex = /https?:\/\/[^\s<>)\]]+/g;
  const matches = content.match(urlRegex) ?? [];
  for (const url of matches) {
    if (seen.has(url)) continue;
    const info = parseEmbedUrl(url);
    if (info) {
      seen.add(url);
      results.push(info);
    }
    if (results.length >= 3) break;
  }
  return results;
}

function CodeBlock({ children, className }: { children: ReactNode; className?: string }) {
  const [copied, setCopied] = useState(false);
  const text = String(children).replace(/\n$/, '');
  const langMatch = /language-([\w-]+)/.exec(className ?? '');
  const lang = langMatch?.[1] ?? 'code';

  const handleCopy = async () => {
    try {
      await navigator.clipboard.writeText(text);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1600);
    } catch {
      // ignore clipboard errors
    }
  };

  return (
    <div className="my-2 overflow-hidden rounded-lg border border-border-subtle bg-app">
      <div className="flex items-center justify-between border-b border-border-subtle bg-surface px-3 py-1 text-[11px] text-text-secondary">
        <span className="font-mono uppercase tracking-wider">{lang}</span>
        <button
          type="button"
          onClick={() => void handleCopy()}
          className="inline-flex items-center gap-1 rounded px-1.5 py-0.5 text-[11px] hover:bg-app hover:text-text-primary transition-colors"
        >
          {copied ? <Check className="h-3 w-3 text-emerald-500" /> : <Copy className="h-3 w-3" />}
          {copied ? 'Copiado' : 'Copiar'}
        </button>
      </div>
      <pre className="overflow-x-auto p-3 text-xs leading-relaxed font-mono text-text-primary">
        <code>{text}</code>
      </pre>
    </div>
  );
}

export function RichMarkdown({ content, className = '' }: RichMarkdownProps) {
  const embeds = extractStandaloneEmbeds(content);

  return (
    <div className={`ao-markdown text-sm leading-relaxed text-text-primary break-words ${className}`}>
      <ReactMarkdown
        remarkPlugins={[remarkGfm]}
        rehypePlugins={[rehypeSanitize]}
        components={{
          a: ({ href, children }) => (
            <a href={href} target="_blank" rel="noopener noreferrer nofollow">
              {children}
            </a>
          ),
          code: ({ className: codeClass, children }) => {
            const isBlock = Boolean(codeClass?.includes('language-')) || String(children).includes('\n');
            if (isBlock) {
              return <CodeBlock className={codeClass}>{children}</CodeBlock>;
            }
            return (
              <code className="rounded bg-app px-1.5 py-0.5 font-mono text-[12px] text-accent border border-border-subtle/70">
                {children}
              </code>
            );
          },
          pre: ({ children }) => <>{children}</>,
        }}
      >
        {content}
      </ReactMarkdown>

      {embeds.length > 0 && (
        <div className="mt-3 space-y-2.5">
          {embeds.map((embed) => (
            <div key={embed.embedUrl} className="overflow-hidden rounded-lg border border-border-subtle bg-app">
              <div className="flex items-center justify-between border-b border-border-subtle bg-surface px-3 py-1.5 text-[11px] text-text-secondary">
                <span className="font-medium text-text-primary">{embed.provider}</span>
                <a
                  href={embed.originalUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="inline-flex items-center gap-1 hover:text-accent"
                >
                  Abrir <ExternalLink className="h-3 w-3" />
                </a>
              </div>
              <iframe
                src={embed.embedUrl}
                title={`${embed.provider} embed`}
                loading="lazy"
                sandbox="allow-scripts allow-same-origin allow-presentation"
                allowFullScreen
                className="aspect-video w-full border-0 bg-black/5"
              />
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
