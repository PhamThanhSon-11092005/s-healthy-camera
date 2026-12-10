import { useState } from "react";
import { ApiError, errorMessage } from "../../app/api/api";
import { CareContent, CareForm, CarePanel, downloadFile, optional, pairs } from "../../shared/ui/CareUi";
import type { CareField } from "../../shared/ui/CareUi";
import { ConfirmationDialog, PageControls } from "../../shared/ui/ManagementUi";
import type { DocumentEntry, MedicalEntry, MedicalGroup, ProfileCareApi } from "../../app/api/profileCareApi";
import { formatDate, useResource } from "../../shared/ui/ui";

const groups: Record<MedicalGroup, string> = {
  "chronic-conditions": "Bệnh nền", histories: "Tiền sử và điều trị", allergies: "Dị ứng",
};

function fieldsFor(group: MedicalGroup, entry?: MedicalEntry): CareField[] {
  const text = (name: keyof MedicalEntry, label: string, max: number, required = false): CareField =>
    ({ name, label, max, required, value: entry?.[name] });
  const notes = { ...text("notes", "Ghi chú", 2000), type: "textarea" };
  if (group === "allergies") return [
    text("allergen", "Tác nhân dị ứng", 160, true), text("allergyType", "Loại dị ứng", 80, true),
    text("reportedSeverity", "Mức độ đã ghi nhận", 80, true), { ...text("manifestations", "Biểu hiện", 2000), type: "textarea" }, notes,
  ];
  if (group === "histories") return [
    text("name", "Tên bệnh hoặc sự kiện", 160, true), { ...text("occurredOn", "Ngày xảy ra", 0), type: "date", max: undefined },
    { ...text("treatment", "Điều trị", 2000), type: "textarea" }, notes,
  ];
  return [text("name", "Tên bệnh nền", 160, true), { name: "diagnosedOn", label: "Ngày chẩn đoán", type: "date", value: entry?.diagnosedOn },
    { name: "monitoring", label: "Đang theo dõi", type: "checkbox", value: entry?.monitoring }, notes];
}

export function MedicalCare({ care, owner }: { care: ProfileCareApi; owner: boolean }) {
  const [group, setGroup] = useState<MedicalGroup>("chronic-conditions");
  return <div className="panel-stack">
    <div className="care-groups" aria-label="Nhóm hồ sơ sức khỏe">
      {pairs(groups).map(([id, label]) => <button className="outline-button" key={id} aria-pressed={group === id}
        onClick={() => setGroup(id)}>{label}</button>)}
    </div>
    <MedicalGroupPanel key={group} care={care} owner={owner} group={group} />
    <MedicalDocuments care={care} owner={owner} />
  </div>;
}

function MedicalGroupPanel({ care, owner, group }: { care: ProfileCareApi; owner: boolean; group: MedicalGroup }) {
  const resource = useResource((signal) => care.medical(group, signal), [care, group]);
  const [draft, setDraft] = useState<MedicalEntry | "new">();
  const [deleting, setDeleting] = useState<MedicalEntry>();
  const entry = draft === "new" ? undefined : draft;
  const fields = fieldsFor(group, entry);
  return <CarePanel title={groups[group]} action={owner && <button className="outline-button" onClick={() => setDraft("new")}>Thêm mục</button>}>
    {owner && draft && <CareForm key={entry?.id ?? "new"} title={entry ? "Sửa thông tin" : "Thêm thông tin"}
      fields={fields} close={() => setDraft(undefined)} save={async (data) => {
        const body = Object.fromEntries(fields.map((field) => [field.name, field.type === "checkbox" ? data.has(field.name) : optional(data, field.name)]));
        await care.saveMedical(group, body, entry?.id);
        setDraft(undefined); resource.refresh();
      }} />}
    <CareContent resource={resource}>{(rows) => rows.length === 0 ? <p>Chưa có thông tin.</p> :
      <ul className="care-records">{rows.map((row) => <li key={row.id}><strong>{row.name ?? row.allergen}</strong>
        {fieldsFor(group, row).filter((field) => !["name", "allergen"].includes(field.name) && field.value != null && field.value !== "")
          .map((field) => <p key={field.name}>{field.label} · {typeof field.value === "boolean" ? field.value ? "Có" : "Không" : field.value}</p>)}
        {owner && <div className="record-actions"><button className="outline-button" onClick={() => setDraft(row)}>Sửa</button>
          <button className="button button-plain" onClick={() => setDeleting(row)}>Xóa</button></div>}
      </li>)}</ul>}</CareContent>
    {deleting && <ConfirmationDialog title="Xóa thông tin sức khỏe" action="Xóa" cancel={() => setDeleting(undefined)}
      confirm={async () => { await care.deleteMedical(group, deleting.id); resource.refresh(); }}>
      <p>{deleting.name ?? deleting.allergen}</p>
    </ConfirmationDialog>}
  </CarePanel>;
}

function MedicalDocuments({ care, owner }: { care: ProfileCareApi; owner: boolean }) {
  const [page, setPage] = useState(0);
  const [uploadKey, setUploadKey] = useState(0);
  const [downloadError, setDownloadError] = useState("");
  const [deleting, setDeleting] = useState<DocumentEntry>();
  const documents = useResource((signal) => care.documents(signal, page), [care, page]);

  async function upload(data: FormData) {
    const file = data.get("file");
    if (!(file instanceof File) || file.size === 0 || file.size > 10 * 1024 * 1024) {
      throw new Error("Chọn tệp có dung lượng lớn hơn 0 và tối đa 10 MB.");
    }
    if (!/\.(pdf|png|jpe?g)$/i.test(file.name)) throw new Error("Chọn tệp PDF, PNG hoặc JPG/JPEG.");
    try {
      await care.upload(file);
    } catch (error) {
      if (error instanceof ApiError && [400, 413, 415].includes(error.status)) {
        throw new Error("Máy chủ từ chối tệp. Hãy kiểm tra định dạng, nội dung và giới hạn 10 MB.");
      }
      throw error;
    }
    setUploadKey((key) => key + 1); setPage(0); documents.refresh();
  }

  async function download(row: DocumentEntry) {
    setDownloadError("");
    try { downloadFile(await care.download(row.id), row.originalName); }
    catch (error) { setDownloadError(errorMessage(error)); }
  }

  return <CarePanel title="Tệp bệnh án">
    {owner && <CareForm key={uploadKey} title="Tải lên tệp bệnh án" fields={[]} save={upload} submitLabel="Tải lên">
      <label>Tệp PDF, PNG, JPG/JPEG, tối đa 10 MB
        <input name="file" type="file" accept=".pdf,.png,.jpg,.jpeg" required /></label>
    </CareForm>}
    {downloadError && <p className="inline-error" role="alert">{downloadError}</p>}
    <CareContent resource={documents}>{(data) => <>
      {!data.items.length && <p>Chưa có tệp bệnh án.</p>}
      <ul className="care-records">{data.items.map((row) => <li key={row.id}>
        <strong>{row.originalName}</strong><p>{Math.ceil(row.sizeBytes / 1024)} KB · {formatDate(row.createdAt)}</p>
        <div className="record-actions"><button className="outline-button" onClick={() => void download(row)}>Tải xuống</button>
          {owner && <button className="button button-plain" onClick={() => setDeleting(row)}>Xóa tệp</button>}</div>
      </li>)}</ul>
      <PageControls page={page} total={data.totalPages} select={setPage} />
    </>}</CareContent>
    {deleting && <ConfirmationDialog title="Xóa tệp bệnh án" action="Xóa tệp" cancel={() => setDeleting(undefined)}
      confirm={async () => { await care.deleteDocument(deleting.id); if (documents.data?.items.length === 1) setPage(Math.max(0, page - 1)); documents.refresh(); }}>
      <p>{deleting.originalName}</p>
    </ConfirmationDialog>}
  </CarePanel>;
}

