import { useState } from "react";
import { CareContent, CareForm, CarePanel, dateOffset, fieldText, instant, optional, pairs, vietnamTime } from "../../shared/ui/CareUi";
import { ConfirmationDialog, PageControls } from "../../shared/ui/ManagementUi";
import type { Measurement, MeasurementBucket, MeasurementType, ProfileCareApi } from "../../app/api/profileCareApi";
import { formatDate, useResource } from "../../shared/ui/ui";

const types: Record<MeasurementType, string> = { BLOOD_PRESSURE: "Huyết áp", HEART_RATE: "Nhịp tim", TEMPERATURE: "Nhiệt độ" };
const units: Record<MeasurementType, string> = { BLOOD_PRESSURE: "mmHg", HEART_RATE: "bpm", TEMPERATURE: "C" };
const buckets: Record<MeasurementBucket, string> = { DAY: "Ngày", WEEK: "Tuần", MONTH: "Tháng" };

function chartColumns(from: string, to: string, bucket: MeasurementBucket) {
  const columns = new Map<string, number>();
  for (let day = from; day <= to; day = dateOffset(day, 1)) {
    const weekday = new Date(day).getUTCDay();
    const start = bucket === "DAY" ? day : bucket === "MONTH" ? day.slice(0, 8) + "01"
      : dateOffset(day, -((weekday + 6) % 7));
    if (!columns.has(start)) columns.set(start, columns.size + 1);
  }
  return columns;
}

export function Measurements({ care, owner, accountId }: { care: ProfileCareApi; owner: boolean; accountId: string }) {
  const [filter, setFilter] = useState(() => {
    const to = vietnamTime().slice(0, 10);
    return { type: "BLOOD_PRESSURE" as MeasurementType, from: dateOffset(to, -13), to, bucket: "DAY" as MeasurementBucket };
  });
  const [draft, setDraft] = useState<Measurement | "new">();
  const [newType, setNewType] = useState<MeasurementType>(filter.type);
  const [deleting, setDeleting] = useState<Measurement>();
  const [page, setPage] = useState(0);
  const { type, from, to, bucket } = filter;
  const values = useResource((signal) => care.measurements(type, from, to, signal, page), [care, type, from, to, page]);
  const chart = useResource((signal) => care.chart(type, from, to, bucket, signal), [care, type, from, to, bucket]);
  const edit = draft === "new" ? undefined : draft;
  const editType = edit?.type ?? newType;
  const pressure = editType === "BLOOD_PRESSURE";
  const unit = units[editType];
  const canChange = (row: Measurement) => owner || row.recordedBy === accountId;
  function refresh() { setPage(0); values.refresh(); chart.refresh(); }

  return <div className="panel-stack">
    <CarePanel title="Chỉ số sức khỏe" action={<button className="outline-button" onClick={() => { setNewType(type); setDraft("new"); }}>Nhập chỉ số</button>}>
      {draft && <>
        {!edit && <label className="care-filters">Loại chỉ số cần nhập
          <select value={newType} onChange={(event) => setNewType(event.target.value as MeasurementType)}>
            {pairs(types).map(([key, text]) => <option key={key} value={key}>{text}</option>)}
          </select></label>}
        <CareForm key={edit?.id ?? editType} title={edit ? "Sửa chỉ số" : "Nhập " + types[editType].toLowerCase()} close={() => setDraft(undefined)}
          fields={[
            { name: "value", label: (pressure ? "Tâm thu" : types[editType]) + " (" + unit + ")", type: "number", step: "0.01", required: true, value: edit?.value },
            ...(pressure ? [{ name: "secondaryValue", label: "Tâm trương (mmHg)", type: "number", step: "0.01", required: true, value: edit?.secondaryValue }] : []),
            { name: "measuredAt", label: "Thời điểm đo (giờ Việt Nam)", type: "datetime-local", step: 1, required: true,
              value: edit ? vietnamTime(edit.measuredAt) : vietnamTime() },
            { name: "notes", label: "Ghi chú", type: "textarea", max: 2000, value: edit?.notes },
          ]} save={async (data) => {
            const measured = fieldText(data, "measuredAt");
            await care.saveMeasurement({ type: editType, unit, value: Number(fieldText(data, "value")),
              secondaryValue: pressure ? Number(fieldText(data, "secondaryValue")) : null, measuredAt: instant(measured, edit?.measuredAt),
              notes: optional(data, "notes") }, edit?.id);
            const day = measured.slice(0, 10);
            setFilter({ type: editType, bucket, from: day < from || day > to ? dateOffset(day, -13) : from,
              to: day < from || day > to ? day : to });
            setDraft(undefined); refresh();
          }} />
      </>}
      <CareForm key={[type, bucket, from, to].join(":")} title="Lọc lịch sử đo" submitLabel="Áp dụng" fields={[
        { name: "type", label: "Loại chỉ số", options: pairs(types), value: type },
        { name: "bucket", label: "Gộp điểm theo", options: pairs(buckets), value: bucket },
        { name: "from", label: "Từ ngày", type: "date", value: from, required: true },
        { name: "to", label: "Đến ngày", type: "date", value: to, required: true },
      ]} save={async (data) => {
        const start = fieldText(data, "from"), end = fieldText(data, "to");
        if (start > end || dateOffset(start, 366) < end) throw new Error("Chọn khoảng từ 1 đến 367 ngày.");
        setFilter({ type: fieldText(data, "type") as MeasurementType, bucket: fieldText(data, "bucket") as MeasurementBucket,
          from: start, to: end }); setPage(0);
      }} />
    </CarePanel>
    <CarePanel title={"Biểu đồ " + types[type].toLowerCase()}>
      <CareContent resource={chart}>{(data) => {
        if (!data.points.length) return <p>Chưa có điểm đo trong khoảng đã chọn.</p>;
        const columns = chartColumns(from, to, bucket);
        const ceiling = Math.max(1, ...data.points.flatMap((point) => [point.average, point.secondaryAverage ?? 0]));
        return <>
          <p className="field-note">Trung bình theo {buckets[bucket].toLowerCase()}, đơn vị {data.unit}. Cột trống là khoảng thiếu dữ liệu.
            {type === "BLOOD_PRESSURE" && " Xanh lá là tâm thu, xanh lam là tâm trương."}</p>
          <div className="care-series" style={{ display: "grid", gridTemplateColumns: "repeat(" + columns.size + ", minmax(44px, 1fr))" }}
            aria-label={"Các điểm đo theo " + buckets[bucket].toLowerCase()}>
            {data.points.map((point) => <div className="care-point" key={point.bucketStart}
              style={{ gridColumn: columns.get(point.bucketStart), gridRow: 1 }}>
              <span>{point.average}{point.secondaryAverage != null && "/" + point.secondaryAverage}</span>
              <div className="care-bars" aria-hidden="true"><i className="care-bar" style={{ height: Math.max(1, point.average / ceiling * 100) + "%" }} />
                {point.secondaryAverage != null && <i className="care-bar care-bar-secondary"
                  style={{ height: Math.max(1, point.secondaryAverage / ceiling * 100) + "%" }} />}</div>
              <time dateTime={point.bucketStart}>{point.bucketStart.slice(5)}</time>
            </div>)}
          </div>
        </>;
      }}</CareContent>
    </CarePanel>
    <CarePanel title="Lịch sử đo">
      <CareContent resource={values}>{(data) => <>
        {!data.items.length && <p>Chưa có bản ghi.</p>}
        <ul className="care-records">{data.items.map((row) => <li key={row.id}>
          <strong>{row.type === "BLOOD_PRESSURE" ? "Tâm thu " + row.value + " · Tâm trương " + row.secondaryValue : row.value} {row.unit}</strong>
          <p>{formatDate(row.measuredAt)}{row.notes && " · " + row.notes}</p>
          {canChange(row) && <div className="record-actions"><button className="outline-button" onClick={() => setDraft(row)}>Sửa</button>
            <button className="button button-plain" onClick={() => setDeleting(row)}>Xóa</button></div>}
        </li>)}</ul>
        <PageControls page={page} total={data.totalPages} select={setPage} />
      </>}</CareContent>
    </CarePanel>
    {deleting && <ConfirmationDialog title="Xóa chỉ số" action="Xóa" cancel={() => setDeleting(undefined)}
      confirm={async () => { await care.deleteMeasurement(deleting.id); refresh(); }}>
      <p>{types[deleting.type]} · {formatDate(deleting.measuredAt)}</p>
    </ConfirmationDialog>}
  </div>;
}

