import { Alert, Button, Card, Modal, Select, Space, Table, Tabs, Typography } from 'antd';
import { useEffect, useState } from 'react';

import { ApiError, authorizedBusinessRequest } from './api';

const PATH = '/admin/knowledge/jobs';
const LABELS: Record<string, string> = {
  uploaded: '待解析', parsing: '解析中', ready: '待确认入库', publishing: '入库中', published: '已发布',
  parse_failed: '解析失败', publish_failed: '入库失败',
};

type Job = { id: string; product_id: number; filename: string; status: string; error: string | null; updated_at: string; active?: boolean };
type Preview = { markdown: string; parents: { id: string; section_path: string[]; content: string }[];
  children: { parent_id: string; content: string }[] };
type Detail = Job & { preview: Preview | null };
type Action = 'parse' | 'publish';

function actionFor(job: Job): Action | undefined {
  const timedOut = Date.now() - Date.parse(job.updated_at) >= 60 * 60 * 1000;
  if (job.status === 'uploaded' || job.status === 'parse_failed' || (timedOut && job.status === 'parsing')) return 'parse';
  if (job.status === 'ready' || job.status === 'publish_failed' || (timedOut && job.status === 'publishing')) return 'publish';
}

export function AdminKnowledge({ token, onSessionExpired }: { token: string; onSessionExpired: () => void }) {
  const [products, setProducts] = useState<{ id: number; name: string }[]>([]);
  const [jobs, setJobs] = useState<Job[]>([]);
  const [product, setProduct] = useState<number>();
  const [files, setFiles] = useState<File[]>([]);
  const [fileInput, setFileInput] = useState(0);
  const [detail, setDetail] = useState<Detail>();
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(true);
  const [modal, modalHolder] = Modal.useModal();

  function report(failure: unknown) {
    if (failure instanceof ApiError && (failure.status === 401 || failure.status === 403)) onSessionExpired();
    else setError(failure instanceof Error ? failure.message : '操作失败');
  }

  useEffect(() => {
    const control = new AbortController();
    const options = { signal: control.signal };
    let timer: number | undefined;
    async function refresh() {
      try {
        const rows = await authorizedBusinessRequest<Job[]>(PATH, token, options);
        if (!control.signal.aborted) setJobs(rows);
      } catch (failure) {
        if (!control.signal.aborted) report(failure);
      } finally {
        if (!control.signal.aborted) {
          setLoading(false);
          timer = window.setTimeout(refresh, 5000);
        }
      }
    }
    void refresh();
    void authorizedBusinessRequest<typeof products>('/admin/products', token, options).then(setProducts)
      .catch((failure) => { if (!control.signal.aborted) report(failure); });
    return () => { control.abort(); window.clearTimeout(timer); };
  }, [token]);

  function update(job: Job) {
    setJobs((rows) => [job, ...rows.filter((row) => row.id !== job.id)]);
  }

  async function upload(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!product || !files.length || busy) return;
    setBusy(true);
    setError('');
    const failures: string[] = [];
    try {
      // 逐个提交，沿用单文件大小校验，并让每个 PDF 成为可独立发布的任务。
      for (const file of files) {
        if (!file.name.toLowerCase().endsWith('.pdf') || file.size > 20 * 1024 * 1024) {
          failures.push(`${file.name}：请选择 20 MB 以内的 PDF`);
          continue;
        }
        try {
          const params = new URLSearchParams({ productId: String(product), filename: file.name });
          update(await authorizedBusinessRequest<Job>(`${PATH}?${params}`, token, {
            method: 'POST', body: file, headers: { 'Content-Type': 'application/pdf' },
          }));
          setFiles((pending) => pending.filter((item) => item !== file));
        } catch (failure) {
          if (failure instanceof ApiError && (failure.status === 401 || failure.status === 403)) {
            report(failure);
            break;
          }
          failures.push(`${file.name}：${failure instanceof Error ? failure.message : '上传失败'}`);
        }
      }
      if (failures.length) setError(failures.join('；'));
    } finally {
      setFileInput((key) => key + 1);
      setBusy(false);
    }
  }

  async function remove(job: Job) {
    setBusy(true);
    setError('');
    try {
      await authorizedBusinessRequest<void>(`${PATH}/${job.id}`, token, { method: 'DELETE' });
      setJobs((rows) => rows.filter((row) => row.id !== job.id));
      setDetail((opened) => opened?.id === job.id ? undefined : opened);
    } catch (failure) { report(failure); }
    finally { setBusy(false); }
  }

  async function run(job: Job, action: Action) {
    setBusy(true);
    setError('');
    try {
      update(await authorizedBusinessRequest<Job>(`${PATH}/${job.id}/${action}`, token, { method: 'POST' }));
      if (action === 'publish') setDetail(undefined);
    } catch (failure) { report(failure); }
    finally { setBusy(false); }
  }

  async function preview(job: Job) {
    setError('');
    try { setDetail(await authorizedBusinessRequest<Detail>(`${PATH}/${job.id}`, token)); }
    catch (failure) { report(failure); }
  }

  const current = jobs.find((job) => job.id === detail?.id) ?? detail;
  const previewData = detail?.preview;
  return <Card title="知识库">
    {modalHolder}
    {error && <Alert type="error" showIcon closable message={error} onClose={() => setError('')} style={{ marginBottom: 16 }} />}
    <form onSubmit={upload} style={{ marginBottom: 16 }}>
      <Space wrap>
        <Select aria-label="关联保险商品" placeholder="选择保险商品" value={product} onChange={setProduct} disabled={busy} style={{ width: 250 }}
          options={products.map(({ id, name }) => ({ value: id, label: name }))} />
        <input key={fileInput} type="file" multiple disabled={busy} aria-label="选择条款 PDF" accept="application/pdf,.pdf"
          onChange={(event) => setFiles(Array.from(event.target.files ?? []))} />
        <Button htmlType="submit" type="primary" disabled={!product || !files.length || busy}>上传 PDF{files.length ? `（${files.length}）` : ''}</Button>
      </Space>
      {files.length > 0 && <div>待上传：{files.map((file) => file.name).join("、")}</div>}
    </form>
    <Table rowKey="id" dataSource={jobs} loading={loading} columns={[
      { title: '文件', dataIndex: 'filename' },
      { title: '商品', render: (_, job) => products.find((item) => item.id === job.product_id)?.name ?? `#${job.product_id}` },
      { title: '状态', render: (_, job) => <>{job.status === 'published' ? (job.active ? '当前使用' : '历史版本') : LABELS[job.status] ?? job.status}{job.error && <div>{job.error}</div>}</> },
      { title: '更新时间', render: (_, job) => new Date(job.updated_at).toLocaleString() },
      { title: '操作', render: (_, job) => <Space>
        {actionFor(job) === 'parse' && <Button disabled={busy} onClick={() => void run(job, 'parse')}>{job.status === 'uploaded' ? '解析' : '重试解析'}</Button>}
        {['ready', 'publishing', 'publish_failed', 'published'].includes(job.status) && <Button onClick={() => void preview(job)}>查看切片</Button>}
        <Button danger disabled={busy || ['parsing', 'publishing'].includes(job.status)} onClick={() => modal.confirm({
          title: '删除这份文件？',
          content: job.active ? '顾问将停止使用这份条款，后台历史版本不会自动启用。' : job.filename,
          okText: '删除', okButtonProps: { danger: true }, cancelText: '取消', onOk: () => remove(job),
        })}>删除</Button>
      </Space> },
    ]} />
    <Modal open={Boolean(detail)} width={900} title={detail?.filename} onCancel={() => setDetail(undefined)}
      footer={current && actionFor(current) === 'publish' ? <Button type="primary" loading={busy} onClick={() => modal.confirm({
        title: '发布这版保险条款？', content: '入库成功后，智能顾问将使用这一版内容。', okText: '确认入库', cancelText: '取消',
        onOk: () => run(current, 'publish'),
      })}>确认入库</Button> : null}>
      {previewData && <Tabs items={[
        { key: 'markdown', label: 'Markdown', children: <ChunkText content={previewData.markdown} /> },
        { key: 'parents', label: `父块（${previewData.parents.length}）`, children: <Table size="small" rowKey="id" dataSource={previewData.parents} columns={[
          { title: '章节', render: (_, item) => item.section_path.join(' / ') || '正文' },
          { title: '内容', render: (_, item) => <ChunkText content={item.content} /> },
        ]} /> },
        { key: 'children', label: `子块（${previewData.children.length}）`, children: <Table size="small"
          rowKey={(_, index) => String(index)} dataSource={previewData.children} columns={[
            { title: '父块章节', render: (_, item) => previewData.parents.find((parent) => parent.id === item.parent_id)?.section_path.join(' / ') || '正文' },
            { title: '内容', render: (_, item) => <ChunkText content={item.content} /> },
          ]} /> },
      ]} />}
    </Modal>
  </Card>;
}

function ChunkText({ content }: { content: string }) {
  return <Typography.Paragraph style={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere', maxHeight: 420, overflow: 'auto' }}>{content}</Typography.Paragraph>;
}
