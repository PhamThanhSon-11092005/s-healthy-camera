import { useMemo } from "react";
import type { Api, Profile } from "../app/api/api";
import type { CareRoute } from "../app/careNavigation";
import { CareDiary } from "../features/diary/CareDiary";
import { MedicalCare } from "../features/medical/MedicalCare";
import { Measurements } from "../features/measurements/Measurements";
import { SosCare } from "../features/sos/SosCare";
import { Appointments, Medications } from "../features/reminders/Reminders";
import { Shifts } from "../features/shifts/Shifts";
import { Incidents } from "../features/incidents/Incidents";

export function ProfileCare({ api, profile, accountId, route }: {
  api: Api; profile: Profile; accountId: string; route: CareRoute;
}) {
  const care = useMemo(() => api.care(profile.id), [api, profile.id]);
  const owner = profile.ownerAccountId === accountId;
  const initialId = route.resourceId;
  switch (route.area) {
    case "diary": return <CareDiary care={care} />;
    case "medical": return <MedicalCare care={care} owner={owner} />;
    case "measurements": return <Measurements care={care} owner={owner} accountId={accountId} />;
    case "sos": return <SosCare care={care} api={api} profile={profile} initialId={initialId} />;
    case "medications": return <Medications care={care} owner={owner} initialId={initialId} />;
    case "appointments": return <Appointments care={care} owner={owner} initialId={initialId} />;
    case "shifts": return <Shifts care={care} api={api} profile={profile} accountId={accountId} initialId={initialId} />;
    case "incidents": return <Incidents api={api} care={care} profile={profile} accountId={accountId} initialId={initialId} />;
  }
}

