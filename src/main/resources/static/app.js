const $ = id => document.getElementById(id);
const SVG = "http://www.w3.org/2000/svg";
const W = 1080, H = 300, FLOOR = 244, TOP = 40;
const clock = iso => iso.slice(11, 16);

function el(tag, className, text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text !== undefined) node.textContent = text;
  return node;
}

function svg(tag, attributes, text) {
  const node = document.createElementNS(SVG, tag);
  for (const [key, value] of Object.entries(attributes)) node.setAttribute(key, value);
  if (text !== undefined) node.textContent = text;
  return node;
}

function light(id, on) {
  document.querySelectorAll(`[data-evidence="${CSS.escape(id)}"]`).forEach(node => {
    if (node.matches(".pin")) node.setAttribute("r", on ? 10 : 6);
    else node.classList.toggle("lit", on);
  });
  const item = $("evidence").querySelector(`[data-evidence="${CSS.escape(id)}"] .text`);
  $("caption").textContent = on && item ? item.textContent : $("caption").dataset.idle;
}

function linked(node, id) {
  node.addEventListener("mouseenter", () => light(id, true));
  node.addEventListener("mouseleave", () => light(id, false));
  node.addEventListener("focus", () => light(id, true));
  node.addEventListener("blur", () => light(id, false));
  return node;
}

function chips(ids) {
  return ids.map(id => linked(el("button", "chip", id), id));
}

// Background of the chart by time of day, dark enough for the curve at any hour.
const SKY = [[0, 0x172033], [5, 0x1d2942], [6, 0x8f6f72], [7.5, 0x4a6488], [17, 0x4a6488], [18.5, 0x84606f], [20, 0x1d2942], [24, 0x172033]];

function skyColor(hour) {
  const next = SKY.findIndex(([at]) => at >= hour) || 1;
  const [[fromHour, from], [toHour, to]] = [SKY[next - 1], SKY[next]];
  const share = (hour - fromHour) / (toHour - fromHour);
  const mix = shift => Math.round((from >> shift & 255) + ((to >> shift & 255) - (from >> shift & 255)) * share);
  return `rgb(${mix(16)} ${mix(8)} ${mix(0)})`;
}

function drawTimeline(report, window, series) {
  const sky = $("sky");
  sky.querySelectorAll(":scope > :not(title)").forEach(node => node.remove());
  const times = series.points.map(p => Date.parse(p.at));
  const start = Date.parse(window.from), end = Date.parse(window.to);
  const peak = Math.max(...series.points.map(p => p.value));
  // A quiet night has to look quiet, so small values do not fill the whole height.
  const top = Math.max(peak, 1000);
  const x = t => 24 + (t - start) / (end - start) * (W - 48);
  const y = v => FLOOR - v / top * (FLOOR - TOP);

  $("sky-title").textContent = `Latency of ${series.service} between ${clock(window.from)} and ${clock(window.to)} UTC, highest value ${Math.round(peak)} milliseconds`;

  const defs = svg("defs", {});
  const gradient = svg("linearGradient", { id: "daylight" });
  for (let i = 0; i <= 24; i++) {
    const hour = new Date(start + (end - start) * i / 24);
    gradient.append(svg("stop", { offset: i / 24, "stop-color": skyColor(hour.getUTCHours() + hour.getUTCMinutes() / 60) }));
  }
  defs.append(gradient);
  sky.append(defs, svg("rect", { width: W, height: H, fill: "url(#daylight)" }));

  const line = series.points.map((p, i) => `${i ? "L" : "M"}${x(times[i]).toFixed(1)} ${y(p.value).toFixed(1)}`).join("");
  sky.append(svg("path", { d: `${line}L${x(times.at(-1))} ${FLOOR}L${x(times[0])} ${FLOOR}Z`, fill: "#ffd27a", "fill-opacity": .16 }));
  sky.append(svg("path", { d: line, fill: "none", stroke: "#ffd27a", "stroke-width": 2, "stroke-linejoin": "round" }));

  const hours = (end - start) / 3600000;
  const step = (hours > 8 ? 4 : hours > 3 ? 1 : 0.5) * 3600000;
  for (let t = start; t <= end; t += step) {
    const anchor = t === start ? "start" : t === end ? "end" : "middle";
    sky.append(svg("text", { x: x(t), y: H - 14, fill: "#eef1f6", "text-anchor": anchor }, clock(new Date(t).toISOString())));
  }

  const placed = [];
  [...report.evidence].sort((a, b) => a.at.localeCompare(b.at)).forEach(e => {
    const at = x(Date.parse(e.at));
    let level = 0;
    while (placed.some(pin => pin.level === level && Math.abs(pin.at - at) < 15)) level++;
    placed.push({ at, level });
    const pin = svg("circle", { class: "pin", cx: at, cy: FLOOR - level * 15, r: 6, fill: e.kind === "ALARM" ? "#ff7a55" : "#fff", stroke: "#172033", "stroke-width": 2, "data-evidence": e.id });
    sky.append(linked(pin, e.id));
  });
}

function fill(list, items, toNode) {
  $(`${list}-box`).hidden = items.length === 0;
  $(list).replaceChildren(...items.map(toNode));
}

function show({ window, report, latency }) {
  $("headline").textContent = report.headline;
  $("explanation").replaceChildren(report.explanation, ...chips(report.explanationEvidence));

  fill("findings", report.findings, finding => {
    const item = el("li", "", finding.claim);
    item.append(...chips(finding.evidence));
    return item;
  });
  fill("steps", report.nextSteps, step => el("li", "", step));
  fill("rejected", report.rejected, rejected => {
    const item = el("li");
    item.append(el("span", "claim", rejected.claim), el("span", "why", rejected.reason));
    return item;
  });

  const byTime = [...report.evidence].sort((a, b) => a.at.localeCompare(b.at));
  $("evidence").replaceChildren(...byTime.map(e => {
    const item = el("li");
    item.dataset.evidence = e.id;
    item.append(el("span", "id", e.id), el("time", "", clock(e.at)), el("span", "text", e.summary));
    return linked(item, e.id);
  }));

  // Every service has a latency curve. The one with the highest peak is the one worth showing.
  const peak = series => Math.max(...series.points.map(p => p.value));
  const series = [...latency].sort((a, b) => peak(b) - peak(a))[0];
  document.querySelector(".timeline").hidden = !series;
  if (series) {
    const confidence = { HIGH: "High", MEDIUM: "Medium", LOW: "Low" }[report.confidence];
    $("caption").dataset.idle = `Slowest 1% of requests to ${series.service}, times in UTC. ${confidence} confidence, based on ${report.evidence.length} observations.`;
    $("caption").textContent = $("caption").dataset.idle;
    drawTimeline(report, window, series);
  }
  $("report").hidden = false;
}

async function investigate() {
  const button = $("ask").querySelector("button");
  const status = $("status");
  button.disabled = true;
  status.className = "";
  status.textContent = "Looking at alarms, metrics and logs…";
  try {
    const response = await fetch("invocations", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ question: $("question").value, hours: Number($("hours").value) }),
    });
    if (!response.ok) throw new Error(`The agent answered with status ${response.status}.`);
    show(await response.json());
    status.textContent = "";
  } catch (error) {
    status.className = "failed";
    status.textContent = `${error.message} The log of the application has the details.`;
  } finally {
    button.disabled = false;
  }
}

$("ask").addEventListener("submit", event => {
  event.preventDefault();
  investigate();
});

document.querySelectorAll(".link").forEach(link => link.addEventListener("click", () => {
  $("question").value = link.dataset.question;
  $("hours").value = link.dataset.hours;
  investigate();
}));
