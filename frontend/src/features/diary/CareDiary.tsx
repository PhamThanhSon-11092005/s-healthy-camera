import { useState } from "react";
import type { ProfileCareApi, DiaryCategory, DiaryEntry } from "../../app/api/profileCareApi";
import { ConfirmationDialog } from "../../shared/ui/ManagementUi";
import { formatDate, useResource } from "../../shared/ui/ui";
import { CareContent, CareForm, CarePanel, fieldText, instant, pairs, vietnamTime } from "../../shared/ui/CareUi";

const categories: Record<DiaryCategory, string> = {
  MEAL: "Ăn uống", SLEEP: "Giấc ngủ", ACTIVITY: "Hoạt động", CONDITION: "Tình trạng", OTHER: "Khác",
};

export function CareDiary({ care }: { care: ProfileCareApi }) {
  const [day, setDay] = useState(() => vietnamTime().slice(0, 10));
  const [draft, setDraft] = useState<DiaryEntry | "new">();
  const [deleting, setDeleting] = useState<DiaryEntry>();
  const summary = useResource((signal) => care.diary(signal, day), [care, day]);
  const entry = draft === "new" ? undefined : draft;
  return <CarePanel title="Nhật ký chăm sóc" action={<button className="outline-button" onClick={() => setDraft("new")}>Thêm bản ghi</button>}>
    <div className="care-filters"><label>Ngày nhật ký<input type="date" value={day} onChange={(event) => {
      if (event.target.value) { setDay(event.target.value); setDraft(undefined); }
    }} /></label></div>
    {draft && <CareForm key={entry?.id ?? "new"} title={entry ? "Sửa bản ghi" : "Thêm bản ghi"} close={() => setDraft(undefined)}
      fields={[
        { name: "category", label: "Nhóm", options: pairs(categories), value: entry?.category, required: true },
        { name: "occurredAt", label: "Thời điểm (giờ Việt Nam)", type: "datetime-local", required: true, step: 1,
          value: entry ? vietnamTime(entry.occurredAt) : day === vietnamTime().slice(0, 10) ? vietnamTime() : day + "T09:00:00" },
        { name: "content", label: "Nội dung", type: "textarea", required: true, max: 2000, value: entry?.content },
      ]} save={async (data) => {
        const time = fieldText(data, "occurredAt");
        await care.saveDiary({ category: fieldText(data, "category") as DiaryCategory, occurredAt: instant(time, entry?.occurredAt),
          content: fieldText(data, "content") }, entry?.id);
        setDay(time.slice(0, 10)); setDraft(undefined); summary.refresh();
      }} />}
    <CareContent key={day} resource={summary}>{(value) => !value.totalEntries ? <p>Chưa có bản ghi trong ngày.</p> : <>
      <p>Tổng cộng {value.totalEntries} bản ghi</p>
      {pairs(categories).map(([key, label]) => {
        const rows = value.entries[key] ?? [];
        return rows.length > 0 && <div key={key}><h3>{label} · {rows.length}</h3><ul className="care-records">
          {rows.map((row) => <li key={row.id}><time>{formatDate(row.occurredAt)}</time><p>{row.content}</p>
            <div className="record-actions">
              <button className="outline-button" onClick={() => setDraft(row)}>Sửa</button>
              <button className="button button-plain" onClick={() => setDeleting(row)}>Xóa</button>
            </div>
          </li>)}
        </ul></div>;
      })}
    </>}</CareContent>
    {deleting && <ConfirmationDialog title="Xóa bản ghi nhật ký" action="Xóa bản ghi" cancel={() => setDeleting(undefined)}
      confirm={async () => { await care.deleteDiary(deleting.id); summary.refresh(); }}>
      <p>{deleting.content}</p>
    </ConfirmationDialog>}
  </CarePanel>;
}

