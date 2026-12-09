// hashtag_pack — FRIDAY Powers Library (pre-installed). Topic dekh kar ready-made hashtags ka pack deta hai (editing, AI, tech, motivation...).
// Gateway: search_powers / use_power. Format: evolution wala (name/description/handler).
"use strict";
async function fetchJson(url, timeoutMs) {
  const ctrl = new AbortController();
  const t = setTimeout(() => ctrl.abort(), timeoutMs || 12000);
  try {
    const res = await fetch(url, { headers: { "User-Agent": "FRIDAY-Powers/1.0" }, signal: ctrl.signal });
    if (!res.ok) throw new Error("HTTP " + res.status);
    return await res.json();
  } finally { clearTimeout(t); }
}
function parseDateSafe(s) {
  const d = new Date(String(s || ""));
  return isNaN(d.getTime()) ? null : d;
}
module.exports = {
  name: "hashtag_pack",
  description: "Topic dekh kar ready-made hashtags ka pack deta hai (editing, AI, tech, motivation...).",
  keywords: ["hashtags","hashtag pack","reel hashtags","video hashtags"],
  argsHint: "topic: string",
  sampleArgs: {"topic":"capcut editing"},
  expect: "#CapCut",
  handler: function (args) {
    const t = String(args.topic || "").toLowerCase();
    const BANKS = [
      { keys: ["capcut", "editing", "edit", "alight", "premiere", "vn "], tags: ["#CapCut", "#VideoEditing", "#CapCutTutorial", "#EditingTips", "#ReelsEditing", "#VideoEditor", "#ContentCreator", "#EditKaro", "#TrendingReels", "#ViralReels"] },
      { keys: ["ai", "jarvis", "chatgpt", "automation", "python"], tags: ["#AI", "#ArtificialIntelligence", "#JarvisAI", "#AITools", "#Python", "#Automation", "#TechIndia", "#AIReels", "#FutureTech", "#MachineLearning"] },
      { keys: ["tech", "gadget", "phone", "computer", "coding"], tags: ["#Tech", "#Technology", "#TechTips", "#Gadgets", "#Coding", "#Developer", "#TechReels", "#Innovation", "#Smartphone", "#TechNews"] },
      { keys: ["motivat", "success", "hustle", "life"], tags: ["#Motivation", "#Success", "#Hustle", "#NeverGiveUp", "#MotivationalReels", "#SelfGrowth", "#Mindset", "#DailyMotivation", "#Inspiration", "#Goals"] },
      { keys: ["funny", "comedy", "meme"], tags: ["#Comedy", "#Funny", "#FunnyReels", "#ComedyVideo", "#Meme", "#HasnaManaHai", "#FunnyVideo", "#Laugh", "#Entertainment", "#Viral"] },
      { keys: ["fitness", "gym", "workout", "yoga"], tags: ["#Fitness", "#Gym", "#Workout", "#FitnessMotivation", "#GymLife", "#HealthyLifestyle", "#FitIndia", "#Bodybuilding", "#Yoga", "#TrainHard"] },
      { keys: ["food", "recipe", "cooking", "khana"], tags: ["#Food", "#Foodie", "#Recipe", "#Cooking", "#FoodReels", "#IndianFood", "#Yummy", "#FoodLover", "#HomeCooking", "#Tasty"] },
      { keys: ["travel", "vlog", "trip", "ghumna"], tags: ["#Travel", "#TravelIndia", "#Vlog", "#TravelReels", "#Wanderlust", "#TravelGram", "#Explore", "#IncredibleIndia", "#Trip", "#Adventure"] },
      { keys: ["game", "gaming", "bgmi", "freefire"], tags: ["#Gaming", "#Gamer", "#BGMI", "#GamingCommunity", "#Esports", "#GamePlay", "#ProPlayer", "#GamingReels", "#IndiaGaming", "#LevelUp"] },
      { keys: ["study", "exam", "padhai", "student"], tags: ["#Study", "#StudyMotivation", "#StudentLife", "#ExamPrep", "#StudyGram", "#Education", "#Padhai", "#Students", "#StudyTips", "#UPSC"] },
    ];
    const bank = BANKS.find((b) => b.keys.some((k) => t.includes(k)));
    const tags = bank ? bank.tags : ["#Creator", "#ViralReels", "#Trending", "#Reels", "#ContentCreator", "#Explore", "#NewVideo", "#India", "#DailyPost", "#TrendingNow"];
    return `'${args.topic}' ke liye hashtag pack (${tags.length}):\n${tags.join(" ")}\nTip: caption me 8-12 hashtags kaafi hain, sab ek saath mat chipkao.`;
  },
  selfTest: async function (ctx) {
    try {
      const r = await module.exports.handler(module.exports.sampleArgs || {}, ctx || {});
      const s = typeof r === "string" ? r : JSON.stringify(r);
      if (!s || s.startsWith("Error")) return false;
      const exp = module.exports.expect;
      if (exp && !s.includes(exp)) return false;
      return true;
    } catch { return false; }
  },
};
