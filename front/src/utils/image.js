/**
 * 将数据库中的绝对路径转为前端可加载的地址。
 * 开发环境通过 Vite 代理 /uploads 访问后端静态资源。
 */
export function resolveImageSrc(url) {
  if (!url) return ''
  const match = url.match(/\/uploads\/[^\s?#]+/)
  if (match) return match[0]
  return url
}
