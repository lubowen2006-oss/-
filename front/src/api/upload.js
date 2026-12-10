import request from './request'

/**
 * 上传图片，返回绝对路径 URL
 *
 * WO-12：storage 可选 minio（默认，头像/旧图）或 oss（仅报销凭证）；
 * 默认不传 storage 参数，保持原 MinIO 行为与响应结构不变。
 */
export async function uploadImage(file, storage = 'minio') {
  const formData = new FormData()
  formData.append('file', file)
  const res = await request.post('/file/upload', formData, {
    params: storage && storage !== 'minio' ? { storage } : {},
    headers: { 'Content-Type': 'multipart/form-data' }
  })
  return res.data.url
}
