package com.zannan.jobhunt;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Native data model, JSON-compatible with the original JobHunt HTML app. */
public class Job {
    public String id;
    public String stage;
    public String title;
    public String company;
    public String status;
    public String source = "";
    public String location;
    public String salary;
    public String contactName;
    public String phone;
    public String email = "";
    public String link;
    public String notes;
    public long updatedAt;
    public long reminderAt;
    public String reminderType = "notification";

    public static final String[] STAGE_VALUES = {"apply", "followup", "referrals"};
    public static final String[] STAGE_LABELS = {"Apply Today", "Follow-Up", "Referrals"};
    public static final String[] STATUSES = {
            "To Apply", "Enquired", "Applied", "Interviewing", "Rejected"
    };
    public static final String[] DEFAULT_PLATFORMS = {
            "LinkedIn", "Indeed", "Referral"
    };
    public static final long DAY_MS = 24L * 60L * 60L * 1000L;

    public Job copy() {
        Job j = new Job();
        j.id = id;
        j.stage = stage;
        j.title = title;
        j.company = company;
        j.status = status;
        j.source = source;
        j.location = location;
        j.salary = salary;
        j.contactName = contactName;
        j.phone = phone;
        j.email = email;
        j.link = link;
        j.notes = notes;
        j.updatedAt = updatedAt;
        j.reminderAt = reminderAt;
        j.reminderType = reminderType;
        return j;
    }

    public static List<Job> cloneList(List<Job> list) {
        List<Job> out = new ArrayList<>();
        for (Job j : list) out.add(j.copy());
        return out;
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id);
            o.put("stage", stage);
            o.put("title", title);
            o.put("company", company);
            o.put("status", status);
            o.put("source", source);
            o.put("location", location);
            o.put("salary", salary);
            o.put("contactName", contactName);
            o.put("phone", phone);
            o.put("email", email);
            o.put("link", link);
            o.put("notes", notes);
            o.put("updatedAt", updatedAt);
            o.put("reminderAt", reminderAt);
            o.put("reminderType", reminderType);
        } catch (Exception ignored) {
        }
        return o;
    }

    public static String normalizeStage(String raw) {
        String s = raw == null ? "" : raw.trim().toLowerCase();
        if (s.equals("apply") || s.equals("apply today")) return "apply";
        if (s.equals("followup") || s.equals("follow-up")
                || s.equals("follow-up & waiting")) return "followup";
        if (s.equals("referrals") || s.equals("referrals & contacts")) return "referrals";
        return "apply";
    }

    public static String normalizeStatus(String raw) {
        String st = raw == null ? "" : raw.trim();
        for (String s : STATUSES) {
            if (s.equals(st)) return st;
        }
        if (st.equalsIgnoreCase("enquiry")
                || st.equalsIgnoreCase("enquired")) return "Enquired";
        if (st.equals("CV Sent") || st.equals("CV Forwarded")) return "Applied";
        if (st.equals("Chatted") || st.equals("Interview Scheduled")
                || st.equals("Need Interview Date")) return "Interviewing";
        // Offer and On Hold were removed in v5.0; migrate old records to the
        // closest remaining status instead of dropping them to To Apply.
        if (st.equals("Pending") || st.equals("On Hold")) return "Applied";
        if (st.equals("Completed") || st.equals("Offer")) return "Interviewing";
        return "To Apply";
    }

    public static boolean isReferralSource(String source) {
        return source != null && source.trim().equalsIgnoreCase("Referral");
    }

    /** The tab is derived, never picked directly: Referral source wins,
        otherwise To Apply sits in Apply and every later status in Follow-Up. */
    public static String deriveStage(String source, String status) {
        if (isReferralSource(source)) return "referrals";
        return "To Apply".equals(status) ? "apply" : "followup";
    }

    public static Job fromJson(JSONObject item) {
        Job j = new Job();
        if (item == null) item = new JSONObject();
        String id = item.optString("id", "").trim();
        j.id = id.isEmpty()
                ? "job-" + System.currentTimeMillis() + "-"
                + Integer.toString((int) (Math.random() * 46656), 36)
                : id;
        String rawStage = normalizeStage(item.optString("stage", ""));
        String title = item.optString("title", "").trim();
        j.title = title.isEmpty() ? "Untitled Role" : title;
        j.company = item.optString("company", "").trim();
        j.status = normalizeStatus(item.optString("status", ""));
        j.source = item.optString("source", "").trim();
        if (j.source.isEmpty()) {
            j.source = item.optString("platform", "").trim();
        }
        if (j.source.isEmpty() && rawStage.equals("referrals")) {
            j.source = "Referral";
        }
        j.stage = deriveStage(j.source, j.status);
        j.location = item.optString("location", "").trim();
        j.salary = item.optString("salary", "").trim();
        j.contactName = item.optString("contactName", "").trim();
        j.phone = item.optString("phone", "").trim();
        j.email = item.optString("email", "").trim();
        j.link = item.optString("link", "").trim();
        j.notes = item.optString("notes", "").trim();
        long updated = item.optLong("updatedAt", 0);
        j.updatedAt = updated > 0 ? updated : System.currentTimeMillis();
        j.reminderAt = item.optLong("reminderAt", 0);
        j.reminderType = "alarm".equals(item.optString("reminderType", ""))
                ? "alarm" : "notification";
        return j;
    }

    public boolean isStale() {
        if ("apply".equals(stage)) return false;
        if ("Rejected".equals(status)) return false;
        return System.currentTimeMillis() - updatedAt > 3 * DAY_MS;
    }

    public String relativeTime() {
        long diff = Math.max(0, System.currentTimeMillis() - updatedAt);
        long mins = diff / (60L * 1000L);
        long hours = diff / (60L * 60L * 1000L);
        long days = diff / DAY_MS;
        if (mins < 2) return "Just now";
        if (hours < 1) return mins + "m ago";
        if (hours < 24) return hours + "h ago";
        if (days == 1) return "1d ago";
        return days + "d ago";
    }

    public String stageLabel() {
        for (int i = 0; i < STAGE_VALUES.length; i++) {
            if (STAGE_VALUES[i].equals(stage)) return STAGE_LABELS[i];
        }
        return "Apply Today";
    }

    /** UAE phone normalization, ported from the original app. */
    public static class PhoneInfo {
        public String digits = "";
        public String display = "";
        public boolean valid = false;
        public boolean incomplete = false;
    }

    public static PhoneInfo analyzePhone(String rawPhone) {
        PhoneInfo info = new PhoneInfo();
        if (rawPhone == null || rawPhone.trim().isEmpty()) return info;
        String digits = rawPhone.replaceAll("[^0-9]", "");
        if (digits.startsWith("00971")) {
            digits = digits.substring(2);
        }
        if (digits.startsWith("9710") && digits.length() >= 12) {
            digits = "971" + digits.substring(4);
        } else if (digits.startsWith("05") && digits.length() == 10) {
            digits = "971" + digits.substring(1);
        } else if (digits.startsWith("5") && digits.length() == 9) {
            digits = "971" + digits;
        }
        info.digits = digits;
        info.incomplete = digits.length() > 0 && digits.length() < 10;
        info.valid = digits.length() >= 10;
        String display = rawPhone.trim();
        if (digits.startsWith("971") && digits.length() == 12) {
            display = "+971 " + digits.substring(3, 5) + " "
                    + digits.substring(5, 8) + " " + digits.substring(8, 12);
        } else if (!digits.isEmpty()) {
            display = display.startsWith("+") ? display : "+" + digits;
        }
        info.display = display;
        return info;
    }
}
