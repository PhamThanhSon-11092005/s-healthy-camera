import { useState } from "react";
import type { Incident } from "../../app/api/careTypes";
import type { DocumentEntry, ProfileCareApi } from "../../app/api/profileCareApi";
import { CareContent, CareForm, CarePanel, downloadFile, fieldText, instant, optional, vietnamTime } from "../../shared/ui/CareUi";
import { ConfirmationDialog, PageControls } from "../../shared/ui/ManagementUi";
import { useResource } from "../../shared/ui/ui";

export function IncidentEditor({ care, entry, close, saved }: {
  care: ProfileCareApi; entry?: Incident; close: () => void; saved: (incident: Incident) => void;
}) {
  return <CareForm title={entry ? "Sửa sự cố" : "Tạo sự cố thủ công"} close={close}
    fields={[
      { name: "title", label: "Tiêu đề", required: true, max: 160, value: entry?.title },
      { name: "type", label: "Loại sự cố", value: entry?.type ?? "OTHER",
        options: [["FALL", "Té ngã do người chăm sóc ghi nhận"], ["IMMOBILITY", "Nằm bất động"], ["HEALTH", "Sức khỏe"], ["OTHER", "Khác"]] },
      { name: "occurredAt", label: "Thời điểm (giờ Việt Nam)", type: "datetime-local", step: 1, required: true,
        value: entry ? vietnamTime(entry.occurredAt) : vietnamTime() },
      { name: "location", label: "Địa điểm", max: 300, value: entry?.location },
      { name: "description", label: "Mô tả", type: "textarea", required: true, max: 4000, value: entry?.description },
      { name: "notes", label: "Ghi chú", type: "textarea", max: 2000, value: entry?.notes },
      { name: "important", label: "Sự cố quan trọng", type: "checkbox", value: entry?.important ?? false },
    ]} save={async (data) => saved(await care.saveIncident({
      title: fieldText(data, "title"), type: fieldText(data, "type") as Incident["type"],
      description: fieldText(data, "description"), occurredAt: instant(fieldText(data, "occurredAt"), entry?.occurredAt),
      location: optional(data, "location"), notes: optional(data, "notes"), important: data.has("important"), sosId: entry?.sosId ?? null,
    }, entry?.id))} />;
}

function EvidenceFile({ care, documentId, owner, remove }: {
  care: ProfileCareApi; documentId: string; owner: boolean; remove: (file: DocumentEntry) => void;
}) {
  const file = useResource((signal) => care.document(documentId, signal), [care, documentId]);
  return <CareContent resource={file}>{(data) => <>
    <strong>{data.originalName}</strong>
    <CareForm title="Tệp bằng chứng" fields={[]} submitLabel="Tải xuống"
      save={async () => downloadFile(await care.download(data.id), data.originalName)} />
    {owner && <button className="button button-plain" onClick={() => remove(data)}>Gỡ bằng chứng</button>}
  </>}</CareContent>;
}

export function IncidentEvidence({ care, incidentId, owner }: { care: ProfileCareApi; incidentId: string; owner: boolean }) {
  const [page, setPage] = useState(0);
  const [remove, setRemove] = useState<DocumentEntry>();
  const linked = useResource((signal) => care.evidence(incidentId, signal), [care, incidentId]);
  const options = useResource((signal) => care.documents(signal, page), [care, page]);
  return <CarePanel title="Bằng chứng sự cố">
    <CareContent resource={linked}>{(records) => <>
      {!records.length && <p>Chưa gắn bằng chứng.</p>}
      <ul className="care-records">{records.map(({ documentId }) => <li key={documentId}>
        <EvidenceFile care={care} documentId={documentId} owner={owner} remove={setRemove} />
      </li>)}</ul>
      <CareContent resource={options}>{(files) => {
        const available = files.items.filter((file) => !records.some((item) => item.documentId === file.id));
        return <>
          {!available.length && <p>Trang này chưa có tệp bệnh án có thể gắn.</p>}
          {available.length > 0 && <CareForm key={page + ":" + available[0].id} title="Gắn tệp bệnh án của hồ sơ" submitLabel="Gắn bằng chứng"
            fields={[{ name: "documentId", label: "Tệp bệnh án", required: true, value: available[0].id,
              options: available.map((file) => [file.id, file.originalName]) }]} save={async (data) => {
                await care.attachEvidence(incidentId, fieldText(data, "documentId")); linked.refresh();
              }} />}
          <PageControls page={page} total={files.totalPages} select={setPage} />
        </>;
      }}</CareContent>
    </>}</CareContent>
    {remove && <ConfirmationDialog title="Gỡ bằng chứng" action="Gỡ liên kết" cancel={() => setRemove(undefined)}
      confirm={async () => { await care.detachEvidence(incidentId, remove.id); linked.refresh(); }}>
      <p>{remove.originalName} vẫn nằm trong tệp bệnh án.</p>
    </ConfirmationDialog>}
  </CarePanel>;
}

