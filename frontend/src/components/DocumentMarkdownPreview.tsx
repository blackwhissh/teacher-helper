import type { Components } from 'react-markdown'
import ReactMarkdown from 'react-markdown'
import remarkGfm from 'remark-gfm'
import './DocumentMarkdownPreview.css'

type DocumentMarkdownPreviewProps = {
  content: string
  className?: string
}

function isMiniHeadingParagraph(node: { children?: Array<{ type?: string; tagName?: string }> }): boolean {
  const children = node.children
  if (!children || children.length !== 1) return false
  const only = children[0]
  return only.type === 'element' && only.tagName === 'strong'
}

const markdownComponents: Components = {
  p: ({ node, children, ...props }) => {
    if (node && isMiniHeadingParagraph(node)) {
      return (
        <p className="doc-preview-mini-heading" {...props}>
          {children}
        </p>
      )
    }
    return <p {...props}>{children}</p>
  },
  h1: ({ children, ...props }) => (
    <h1 className="doc-preview-heading doc-preview-heading--1" {...props}>
      {children}
    </h1>
  ),
  h2: ({ children, ...props }) => (
    <h2 className="doc-preview-heading doc-preview-heading--2" {...props}>
      {children}
    </h2>
  ),
  h3: ({ children, ...props }) => (
    <h3 className="doc-preview-heading doc-preview-heading--3" {...props}>
      {children}
    </h3>
  ),
  table: ({ children, ...props }) => (
    <div className="doc-preview-table-wrap">
      <table className="doc-preview-table" {...props}>
        {children}
      </table>
    </div>
  ),
}

export function DocumentMarkdownPreview({ content, className }: DocumentMarkdownPreviewProps) {
  const rootClass = ['doc-preview', className].filter(Boolean).join(' ')

  return (
    <div className={rootClass}>
      <ReactMarkdown remarkPlugins={[remarkGfm]} components={markdownComponents}>
        {content}
      </ReactMarkdown>
    </div>
  )
}
