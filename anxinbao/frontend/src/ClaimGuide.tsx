import { Button, Card } from 'antd';

const applicationForm = `安心保演示理赔申请表

保单号：
联系称呼：
出险日期：
事件经过：
申请金额：
附件清单：
`;

export function ClaimGuide() {
  return (
    <Card size="small" title="理赔演示指引">
      <ol>
        <li>在「保单」中查看保单号和保障状态。</li>
        <li>下载演示申请表，用虚构信息填写出险经过和拟附材料。</li>
        <li>在「理赔记录」中查看已有演示案件的进度和详情。</li>
      </ol>
      <Button href={`data:text/plain;charset=utf-8,${encodeURIComponent('\uFEFF' + applicationForm)}`}
        download="安心保演示理赔申请表.txt">下载演示申请表</Button>
    </Card>
  );
}
