/* FPO Member & Shareholding Registry — the local interface.
 *
 * Every rule lives in the Java domain behind /api; this file only draws the
 * answers. Each change returns the whole state, which is redrawn. All user
 * text goes in with textContent, never as markup. */
(function () {
  "use strict";

  var S = null;             // the last /api/state
  var memberSel = null;     // folio open in the member panel ("" = admitting)
  var directorSel = null;   // director id open (0 = adding)
  var meetingSel = null;    // meeting id open

  function el(tag, cls, text) {
    var n = document.createElement(tag);
    if (cls) n.className = cls;
    if (text !== undefined && text !== null) n.textContent = String(text);
    return n;
  }
  function byId(id) { return document.getElementById(id); }
  function clear(n) { while (n.firstChild) n.removeChild(n.firstChild); }
  function row(cells, header) {
    var tr = el("tr");
    cells.forEach(function (c) {
      var td = el(header ? "th" : "td");
      if (c instanceof Node) td.appendChild(c); else td.textContent = c == null ? "" : String(c);
      tr.appendChild(td);
    });
    return tr;
  }
  function chip(text, colour) { return el("span", "chip " + colour, text); }
  function button(text, onClick) { var b = el("button", "", text); b.type = "button"; b.addEventListener("click", onClick); return b; }
  function link(text, href, download) {
    var a = el("a", "", text); a.href = href;
    if (!download) { a.target = "_blank"; a.rel = "noopener"; }
    return a;
  }
  function option(value, label) { var o = el("option", "", label); o.value = value; return o; }
  function q(params) {
    return "?" + Object.keys(params).map(function (k) { return encodeURIComponent(k) + "=" + encodeURIComponent(params[k]); }).join("&");
  }

  function flash(msg, level) {
    var box = byId("flash");
    box.textContent = msg || "";
    if (level) box.setAttribute("data-level", level); else box.removeAttribute("data-level");
    box.hidden = !msg;
  }

  function api(method, path, body) {
    var opts = { method: method, headers: {} };
    if (body !== undefined) { opts.headers["Content-Type"] = "application/json"; opts.body = JSON.stringify(body); }
    return fetch(path, opts).then(function (r) {
      return r.json().then(function (j) {
        if (!r.ok) throw new Error(j && j.error ? j.error : "the tool returned " + r.status);
        return j;
      });
    });
  }
  // A change: send it, redraw from the answer, say what happened.
  function change(method, path, body, message) {
    return api(method, path, body).then(function (s) { S = s; draw(); flash(message, "ok"); return s; })
      .catch(function (e) { flash(e.message, "bad"); throw e; });
  }
  function quiet(p) { p.catch(function () { /* already shown in the flash */ }); }

  function memberByFolio(f) { return S.members.filter(function (m) { return m.folio === f; })[0]; }
  function activeMembers() { return S.members.filter(function (m) { return m.active; }); }
  function memberLabel(m) { return m.folio + " · " + m.name + (m.village ? " · " + m.village : ""); }

  /* ---------- tabs ---------- */

  var tabs = document.querySelectorAll("[data-tab]");
  Array.prototype.forEach.call(tabs, function (b) {
    b.addEventListener("click", function () { showTab(b.getAttribute("data-tab")); });
  });
  function showTab(name) {
    Array.prototype.forEach.call(tabs, function (b) { b.setAttribute("aria-selected", String(b.getAttribute("data-tab") === name)); });
    Array.prototype.forEach.call(document.querySelectorAll("[data-panel]"), function (p) { p.hidden = p.getAttribute("data-panel") !== name; });
  }

  /* ---------- drawing ---------- */

  function draw() {
    byId("data-file").textContent = S.dataFile;
    byId("data-file").title = "Your registers are stored in " + S.dataFile;
    byId("company-title").textContent = S.company.name || "FPO member & shareholding registry";
    drawOverview(); drawMembers(); drawMember(); drawShares(); drawDirectors(); drawDirector(); drawMeetings(); drawMeeting();
  }

  function stat(k, v) { var d = el("div", "stat"); d.appendChild(el("div", "k", k)); d.appendChild(el("div", "v", v)); return d; }

  function drawOverview() {
    var s = S.summary, box = byId("stats");
    clear(box);
    box.appendChild(stat("Active members", s.activeMembers));
    box.appendChild(stat("Women", s.women + " (" + s.womenPercent + "%)"));
    box.appendChild(stat("Small, marginal, landless", s.smallMarginalPercent + "%"));
    box.appendChild(stat("Shares issued", s.issued));
    box.appendChild(stat("Paid-up capital ₹", s.paidUp));
    box.appendChild(stat("Directors in office", s.directorsInOffice));

    var ul = byId("findings");
    clear(ul);
    if (!S.findings.length) ul.appendChild(el("li", "", "No findings."));
    S.findings.forEach(function (f) {
      var li = el("li", f.severity === "BLOCKER" ? "bad" : f.severity === "WARNING" ? "warn" : "");
      li.appendChild(el("strong", "", f.severity.toLowerCase()));
      li.appendChild(document.createTextNode(f.message + " "));
      li.appendChild(el("span", "hint", "· " + f.source));
      ul.appendChild(li);
    });

    var t = byId("registers");
    clear(t);
    t.appendChild(row(["Register", "", ""], true));
    Object.keys(S.registers).forEach(function (k) {
      t.appendChild(row([S.registers[k], link("Open printable", "/api/register.html" + q({ kind: k })),
        link("Download CSV", "/api/register.csv" + q({ kind: k }), true)]));
    });
  }

  function drawMembers() {
    var t = byId("members"), f = byId("member-filter").value.trim().toLowerCase();
    clear(t);
    if (!S.members.length) { t.appendChild(row(["No members yet. Admit the first one below."])); return; }
    t.appendChild(row(["Folio", "Name", "Village", "Land (ha)", "Class", "Shares", "Distinctive nos.", "Status", ""], true));
    S.members.filter(function (m) {
      return !f || (m.folio + " " + m.name + " " + m.village).toLowerCase().indexOf(f) >= 0;
    }).forEach(function (m) {
      var status = m.ceased ? chip("ceased " + m.ceased, "grey") : m.shares > 0 ? chip("active", "green") : chip("no shares", "amber");
      var tr = row([m.folio, m.name, m.village, m.operatedHa, m["class"], m.shares, m.numbers, status,
        button("Open", function () { memberSel = m.folio; drawMember(); byId("member-panel").scrollIntoView({ block: "nearest" }); })]);
      if (m.folio === memberSel) tr.className = "sel";
      t.appendChild(tr);
    });
  }
  byId("member-filter").addEventListener("input", drawMembers);

  var MEMBER_FIELDS = ["name", "guardian", "gender", "category", "address", "village", "phone", "produce", "idType", "idRef", "pan", "nominee", "admitted"];

  function drawMember() {
    var panel = byId("member-panel");
    if (memberSel === null) { panel.hidden = true; return; }
    panel.hidden = false;
    var m = memberSel ? memberByFolio(memberSel) : null;
    byId("member-title").textContent = m ? m.folio + " · " + m.name + (m.ceased ? " (ceased " + m.ceased + ")" : "") : "Admit a member";
    MEMBER_FIELDS.forEach(function (k) {
      byId("m-" + k).value = m ? m[k] : (k === "gender" ? "F" : k === "category" ? "INDIVIDUAL" : k === "idType" ? "NONE" : k === "admitted" ? S.today : "");
    });
    byId("member-extra").hidden = !m;
    if (!m) return;
    var t = byId("land");
    clear(t);
    if (!m.land.length) t.appendChild(row(["No land recorded: counted as landless."]));
    else t.appendChild(row(["Survey no.", "Village", "Area (ha)", "Tenure", ""], true));
    m.land.forEach(function (p, i) {
      t.appendChild(row([p.surveyNo, p.village, p.areaHa, p.tenure.toLowerCase(), button("Remove", function () {
        quiet(change("DELETE", "/api/land" + q({ folio: m.folio, i: i }), undefined, "Land entry removed."));
      })]));
    });
    if (m.land.length) t.appendChild(row(["Total", "", m.operatedHa, m["class"], ""]));
    byId("l-village").value = byId("l-village").value || m.village;
    byId("cease-form").hidden = !!m.ceased;
    if (!byId("c-date").value) byId("c-date").value = S.today;
  }

  byId("new-member").addEventListener("click", function () { memberSel = ""; drawMember(); drawMembers(); byId("m-name").focus(); });

  byId("member-form").addEventListener("submit", function (ev) {
    ev.preventDefault();
    var b = {};
    MEMBER_FIELDS.forEach(function (k) { b[k] = byId("m-" + k).value; });
    if (memberSel) {
      quiet(change("PUT", "/api/member" + q({ folio: memberSel }), b, "Member " + memberSel + " saved."));
    } else {
      quiet(change("POST", "/api/member", b, "Member admitted.").then(function (s) {
        memberSel = s.members[s.members.length - 1].folio; draw();
        flash("Member admitted as " + memberSel + ". Add land and allot shares next.", "ok");
      }));
    }
  });

  byId("land-form").addEventListener("submit", function (ev) {
    ev.preventDefault();
    var b = { surveyNo: byId("l-surveyNo").value, village: byId("l-village").value, area: byId("l-area").value,
      unit: byId("l-unit").value, tenure: byId("l-tenure").value };
    quiet(change("POST", "/api/land" + q({ folio: memberSel }), b, "Land added.").then(function () {
      byId("l-surveyNo").value = ""; byId("l-area").value = "";
    }));
  });

  byId("cease-form").addEventListener("submit", function (ev) {
    ev.preventDefault();
    if (!window.confirm("Record that " + memberSel + " has ceased to be a member?")) return;
    quiet(change("POST", "/api/cease" + q({ folio: memberSel }), { date: byId("c-date").value, reason: byId("c-reason").value },
      "Cessation recorded."));
  });

  /* ---------- shares ---------- */

  function fillMemberSelect(sel, list, blank) {
    var keep = sel.value;
    clear(sel);
    if (blank) sel.appendChild(option("", blank));
    list.forEach(function (m) { sel.appendChild(option(m.folio, memberLabel(m) + " (" + m.shares + ")")); });
    if (keep) sel.value = keep;
  }

  function drawShares() {
    var act = activeMembers();
    fillMemberSelect(byId("a-folio"), act);
    fillMemberSelect(byId("t-from"), act.filter(function (m) { return m.shares > 0; }));
    fillMemberSelect(byId("t-to"), act);
    ["a-date", "t-date"].forEach(function (id) { if (!byId(id).value) byId(id).value = S.today; });
    byId("allot-hint").textContent = "Next distinctive number " + S.summary.nextDistinctive + ". Face value ₹" + S.company.faceValue +
      " per share, fully paid. " + S.summary.issued + " shares issued so far.";

    var t = byId("ledger");
    clear(t);
    if (!S.ledger.length) { t.appendChild(row(["No entries yet."])); return; }
    t.appendChild(row(["#", "Date", "Kind", "From", "To", "Shares", "Distinctive nos.", "Amount ₹", "Authority"], true));
    S.ledger.slice().reverse().forEach(function (e) {
      t.appendChild(row([e.number, e.date, e.kind === "ALLOTMENT" ? chip("allotment", "green") : chip("transfer", "amber"),
        e.from ? e.from + " " + e.fromName : "", e.to + " " + e.toName, e.shares, e.numbers, e.amount, e.authority]));
    });
  }

  byId("allot-form").addEventListener("submit", function (ev) {
    ev.preventDefault();
    var b = { folio: byId("a-folio").value, date: byId("a-date").value, shares: byId("a-shares").value,
      authority: byId("a-authority").value, note: byId("a-note").value };
    quiet(change("POST", "/api/allot", b, b.shares + " shares allotted to " + b.folio + ".").then(function () { byId("a-shares").value = ""; }));
  });

  byId("transfer-form").addEventListener("submit", function (ev) {
    ev.preventDefault();
    var b = { from: byId("t-from").value, to: byId("t-to").value, date: byId("t-date").value, shares: byId("t-shares").value,
      numbers: byId("t-numbers").value, consideration: byId("t-consideration").value, authority: byId("t-authority").value,
      note: byId("t-note").value };
    quiet(change("POST", "/api/transfer", b, "Transfer recorded.").then(function () {
      byId("t-shares").value = ""; byId("t-numbers").value = ""; byId("t-consideration").value = "";
    }));
  });

  byId("undo-ledger").addEventListener("click", function () {
    if (!S.ledger.length) return;
    var last = S.ledger[S.ledger.length - 1];
    if (!window.confirm("Undo ledger entry " + last.number + " (" + last.kind.toLowerCase() + " of " + last.shares + " shares on " + last.date + ")?")) return;
    quiet(change("DELETE", "/api/ledger", undefined, "Entry " + last.number + " undone."));
  });

  /* ---------- board ---------- */

  function directorById(id) { return S.directors.filter(function (d) { return d.id === id; })[0]; }

  function drawDirectors() {
    var t = byId("directors");
    clear(t);
    if (!S.directors.length) { t.appendChild(row(["No directors recorded."])); return; }
    t.appendChild(row(["Name", "DIN", "Member", "Kind", "Designation", "Appointed", "Status", ""], true));
    S.directors.forEach(function (d) {
      var tr = row([d.name, d.din || "—", d.folio, d.kindLabel, d.designation, d.appointed,
        d.inOffice ? chip("in office", "green") : chip(d.ceased ? "left " + d.ceased : "not yet", "grey"),
        button("Open", function () { directorSel = d.id; drawDirector(); drawDirectors(); })]);
      if (d.id === directorSel) tr.className = "sel";
      t.appendChild(tr);
    });
  }

  function drawDirector() {
    var panel = byId("director-panel");
    fillMemberSelect(byId("d-folio"), activeMembers(), "— not a member —");
    if (directorSel === null) { panel.hidden = true; return; }
    panel.hidden = false;
    var d = directorSel ? directorById(directorSel) : null;
    byId("director-title").textContent = d ? d.name : "Add a director";
    byId("d-kind").value = d ? d.kind : "ELECTED";
    byId("d-folio").value = d ? d.folio : "";
    byId("d-name").value = d ? d.name : "";
    byId("d-din").value = d ? d.din : "";
    byId("d-designation").value = d ? d.designation : "";
    byId("d-appointed").value = d ? d.appointed : S.today;
    byId("leave-form").hidden = !d || !!d.ceased;
    if (!byId("dl-date").value) byId("dl-date").value = S.today;
  }

  byId("d-folio").addEventListener("change", function () {
    var m = memberByFolio(byId("d-folio").value);
    if (m && !byId("d-name").value) byId("d-name").value = m.name;
  });
  byId("new-director").addEventListener("click", function () { directorSel = 0; drawDirector(); byId("d-kind").focus(); });

  byId("director-form").addEventListener("submit", function (ev) {
    ev.preventDefault();
    var b = { kind: byId("d-kind").value, folio: byId("d-folio").value, name: byId("d-name").value, din: byId("d-din").value,
      designation: byId("d-designation").value, appointed: byId("d-appointed").value };
    var p = directorSel ? change("PUT", "/api/director" + q({ id: directorSel }), b, "Director saved.")
      : change("POST", "/api/director", b, "Director added.").then(function (s) { directorSel = s.directors[s.directors.length - 1].id; draw(); });
    quiet(p);
  });

  byId("leave-form").addEventListener("submit", function (ev) {
    ev.preventDefault();
    quiet(change("POST", "/api/director/leave" + q({ id: directorSel }), { date: byId("dl-date").value, reason: byId("dl-reason").value },
      "Leaving recorded."));
  });

  /* ---------- meetings ---------- */

  function meetingById(id) { return S.meetings.filter(function (m) { return m.id === id; })[0]; }

  function drawMeetings() {
    var t = byId("meetings");
    clear(t);
    if (!byId("g-date").value) byId("g-date").value = S.today;
    if (!S.meetings.length) { t.appendChild(row(["No meetings recorded."])); return; }
    t.appendChild(row(["Date", "Meeting", "Venue", "Present", "Quorum", "Resolutions", ""], true));
    S.meetings.slice().sort(function (a, b) { return a.date < b.date ? 1 : -1; }).forEach(function (m) {
      var met = m.quorum === 0 ? chip("no members", "amber") : m.date > S.today ? chip("not held yet", "amber")
        : m.present.length >= m.quorum ? chip("met", "green") : chip("not met", "red");
      var tr = row([m.date, m.label, m.venue, m.present.length + " / " + m.entitled.length, met, m.resolutions.length,
        button("Open", function () { meetingSel = m.id; drawMeeting(); drawMeetings(); })]);
      if (m.id === meetingSel) tr.className = "sel";
      t.appendChild(tr);
    });
  }

  function drawMeeting() {
    var panel = byId("meeting-panel");
    var m = meetingSel ? meetingById(meetingSel) : null;
    if (!m) { panel.hidden = true; return; }
    panel.hidden = false;
    byId("meeting-title").textContent = m.label + " · " + m.date + (m.venue ? " · " + m.venue : "");
    byId("meeting-quorum").textContent = (m.entitled.length + " " + (m.type === "BOARD" ? "directors in office" : "members holding shares") +
      " on the day. Quorum " + m.quorum + " (" + m.quorumBasis + "). " + m.present.length + " marked present.");
    var box = byId("attendance");
    clear(box);
    if (!m.entitled.length) box.appendChild(el("p", "hint", m.type === "BOARD" ? "No directors in office on this date." : "No members held shares on this date."));
    m.entitled.forEach(function (e) {
      var lab = el("label");
      var cb = el("input"); cb.type = "checkbox"; cb.value = e.key; cb.checked = m.present.indexOf(e.key) >= 0;
      lab.appendChild(cb);
      lab.appendChild(document.createTextNode((m.type === "BOARD" ? "" : e.key + " ") + e.name + " (" + e.detail + ")"));
      box.appendChild(lab);
    });

    var rt = byId("resolutions");
    clear(rt);
    byId("r-kind").disabled = m.type === "BOARD";
    if (m.type === "BOARD") byId("r-kind").value = "ORDINARY";
    if (!m.resolutions.length) rt.appendChild(row(["No resolutions yet."]));
    else rt.appendChild(row(["#", "Resolution", "Kind", "For", "Against", "Abstain", "Result"], true));
    m.resolutions.forEach(function (r, i) {
      var res = m.results[i];
      rt.appendChild(row(["R" + r.number, r.text, r.kind.toLowerCase(), res["for"], res.against, res.abstain,
        res.passed ? chip("passed", "green") : chip("not passed", "red")]));
    });

    var vt = byId("votes");
    clear(vt);
    if (!m.present.length || !m.resolutions.length) {
      vt.appendChild(row(["Mark attendance and add a resolution to record votes."]));
    } else {
      var head = ["Present"];
      m.resolutions.forEach(function (r) { head.push("R" + r.number); });
      vt.appendChild(row(head, true));
      var names = {};
      m.entitled.forEach(function (e) { names[e.key] = (m.type === "BOARD" ? "" : e.key + " ") + e.name; });
      m.present.forEach(function (p) {
        var cells = [names[p] || p];
        m.resolutions.forEach(function (r) {
          var sel = el("select", "vote");
          sel.setAttribute("aria-label", "Vote of " + (names[p] || p) + " on R" + r.number);
          [["", "—"], ["FOR", "for"], ["AGAINST", "against"], ["ABSTAIN", "abstain"]].forEach(function (o) { sel.appendChild(option(o[0], o[1])); });
          sel.value = r.votes[p] || "";
          sel.addEventListener("change", function () {
            quiet(change("PUT", "/api/vote" + q({ id: m.id, n: r.number }), { voter: p, vote: sel.value }, "Vote saved."));
          });
          cells.push(sel);
        });
        vt.appendChild(row(cells));
      });
      var rest = [""];
      m.resolutions.forEach(function (r) {
        rest.push(button("The rest for", function () {
          quiet(change("PUT", "/api/vote" + q({ id: m.id, n: r.number }), { vote: "FOR" }, "Remaining votes on R" + r.number + " recorded as for."));
        }));
      });
      vt.appendChild(row(rest));
    }
    byId("print-attendance").href = "/api/register.html" + q({ kind: "attendance", id: m.id });
    byId("print-voting").href = "/api/register.html" + q({ kind: "voting", id: m.id });
    byId("csv-voting").href = "/api/register.csv" + q({ kind: "voting", id: m.id });
  }

  function tick(all) {
    Array.prototype.forEach.call(byId("attendance").querySelectorAll("input[type=checkbox]"), function (c) { c.checked = all; });
  }
  byId("all-present").addEventListener("click", function () { tick(true); });
  byId("none-present").addEventListener("click", function () { tick(false); });
  byId("save-attendance").addEventListener("click", function () {
    var who = [];
    Array.prototype.forEach.call(byId("attendance").querySelectorAll("input[type=checkbox]"), function (c) { if (c.checked) who.push(c.value); });
    quiet(change("PUT", "/api/attendance" + q({ id: meetingSel }), { present: who }, who.length + " marked present."));
  });

  byId("meeting-form").addEventListener("submit", function (ev) {
    ev.preventDefault();
    var b = { type: byId("g-type").value, date: byId("g-date").value, venue: byId("g-venue").value };
    quiet(change("POST", "/api/meeting", b, "Meeting added.").then(function (s) {
      meetingSel = s.meetings[s.meetings.length - 1].id; draw(); byId("g-venue").value = "";
    }));
  });

  byId("resolution-form").addEventListener("submit", function (ev) {
    ev.preventDefault();
    quiet(change("POST", "/api/resolution" + q({ id: meetingSel }), { text: byId("r-text").value, kind: byId("r-kind").value },
      "Resolution added.").then(function () { byId("r-text").value = ""; }));
  });
  byId("drop-resolution").addEventListener("click", function () {
    if (!window.confirm("Remove the last resolution and its votes?")) return;
    quiet(change("DELETE", "/api/resolution" + q({ id: meetingSel }), undefined, "Resolution removed."));
  });
  byId("delete-meeting").addEventListener("click", function () {
    if (!window.confirm("Delete this meeting, its attendance and votes?")) return;
    var id = meetingSel;
    meetingSel = null;
    quiet(change("DELETE", "/api/meeting" + q({ id: id }), undefined, "Meeting deleted."));
  });

  /* ---------- company ---------- */

  var COMPANY_FIELDS = ["name", "cin", "registeredOffice", "incorporated", "yearEnd", "faceValue", "generalQuorum", "minDirectors",
    "maxDirectors", "schemeMinMembers", "maxHoldingPercent", "smallMarginalMinPercent", "marginalBelowHa", "smallBelowHa"];

  function fillCompany() { COMPANY_FIELDS.forEach(function (k) { byId("co-" + k).value = S.company[k]; }); }

  byId("company-form").addEventListener("submit", function (ev) {
    ev.preventDefault();
    var b = {};
    COMPANY_FIELDS.forEach(function (k) { b[k] = byId("co-" + k).value; });
    quiet(change("PUT", "/api/company", b, "Company saved.").then(fillCompany));
  });

  api("GET", "/api/state").then(function (s) {
    S = s; draw(); fillCompany();
    if (!S.company.name) { showTab("company"); flash("Start with the company's particulars.", "ok"); }
  }).catch(function (e) { flash(e.message, "bad"); });
})();
