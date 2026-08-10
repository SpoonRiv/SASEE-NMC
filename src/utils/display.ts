/**
 * 后端状态码与持久化字段继续沿用“工时”，这里只转换用户可见文案。
 */
export function displayBusinessText(value: string) {
  return value
    .replace(/工作时长/g, '工作积分')
    .replace(/工时/g, '工作积分')
    .replace(/小时/g, '积分')
    .replace(/时长/g, '积分')
    .replace(/(\d+(?:\.\d+)?)\s*h\b/gi, '$1 积分')
}
