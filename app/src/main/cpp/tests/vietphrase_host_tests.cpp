#include "vp_engine.h"
#include "vpd_format.h"

#include <cstdio>
#include <cstdlib>
#include <filesystem>
#include <fstream>
#include <string>
#include <vector>

namespace fs = std::filesystem;

namespace {

int gPassed = 0;
int gFailed = 0;

void check(bool cond, const char* name, const std::string& detail = "") {
    if (cond) {
        ++gPassed;
        std::printf("[PASS] %s\n", name);
    } else {
        ++gFailed;
        std::printf("[FAIL] %s | %s\n", name, detail.c_str());
    }
}

void writeUtf8File(const fs::path& p, const std::string& content) {
    std::ofstream ofs(p, std::ios::binary | std::ios::trunc);
    ofs.write(content.data(), static_cast<std::streamsize>(content.size()));
}

bool contains(const std::string& hay, const std::string& needle) {
    return hay.find(needle) != std::string::npos;
}

} // namespace

int main() {
    fs::path dir = fs::temp_directory_path() / "vp_host_tests";
    fs::create_directories(dir);

    const fs::path vpTxt = dir / "VietPhrase.txt";
    const fs::path gnTxt = dir / "Names.txt";
    const fs::path paTxt = dir / "PhienAm.txt";
    const fs::path lnTxt = dir / "LuatNhan.txt";
    const fs::path t2sTxt = dir / "T2S.txt";

    const fs::path vpVpd = dir / "VietPhrase.vpd";
    const fs::path gnVpd = dir / "Names.vpd";
    const fs::path paVpd = dir / "PhienAm.vpd";

    writeUtf8File(
        vpTxt,
        "研究=nghiên cứu\n"
        "生命=sinh mệnh/sự sống\n"
        "的=của\n"
        "起源=khởi nguyên/khởi nguồn\n"
        "古老=cổ xưa\n"
        "山峰=ngọn núi\n"
        "白色=màu trắng/trắng\n"
        "长剑=trường kiếm\n"
        "林中=trong rừng\n"
        "回来=trở lại\n"
        "的时候=lúc/khi\n"
        "如果=nếu như\n"
        "的话=thì\n"
        "他=hắn\n"
        "不=không\n"
        "来=tới\n"
        "道=đạo/nói\n"
        "说=nói\n"
        "很=rất\n"
        "重要=quan trọng\n"
        "对=đối\n"
        "在=ở\n"
        "房间=phòng\n"
        "里=trong\n"
        "第十二章=Chương 12\n"
        "能量=năng lượng\n"
        "利爪=lợi trảo/vuốt sắc\n"
        "暴君=bạo quân\n"
        "回来的时候=khi trở về\n"
        "宗主=tông chủ\n"
        "挑衅=khiêu khích\n"
        "米=gạo\n"
        "五六=năm sáu\n"
        "半透明=bán trong suốt\n"
        "撕裂=xé rách\n"
        "细微=rất nhỏ\n"
        "扭曲=vặn vẹo\n"
        "被=bị\n"
    );

    writeUtf8File(
        gnTxt,
        "林动=Lâm Động\n"
        "青云宗=Thanh Vân Tông\n"
        "罗峰=La Phong\n"
        "能量=Energon\n"
        "利爪=Talon\n"
        "白银=Shirogane\n"
        "渡鸦=Raven\n"
        "暴君={Bạo Quân}\n"
        "火影=Hỏa Ảnh|Naruto\n"
    );

    writeUtf8File(
        paTxt,
        "林=lâm\n"
        "动=động\n"
        "中=trung\n"
        "山=sơn\n"
        "峰=phong\n"
        "剑=kiếm\n"
        "罗=la\n"
        "白=bạch\n"
        "银=ngân\n"
        "渡=độ\n"
        "鸦=nha\n"
    );

    writeUtf8File(
        lnTxt,
        "对{0}说=nói với {0}\n"
        "在{0}里=ở trong {0}\n"
    );

    writeUtf8File(
        t2sTxt,
        "動=动\n"
        "劍=剑\n"
        "長=长\n"
        "說=说\n"
    );

    int64_t vpCount = vp::compileTxtToVpd(vpTxt.string(), vpVpd.string(), true);
    int64_t gnCount = vp::compileTxtToVpd(gnTxt.string(), gnVpd.string(), false);
    int64_t paCount = vp::compileTxtToVpd(paTxt.string(), paVpd.string(), false);

    check(vpCount >= 23, "VpdCompiler VietPhrase", std::to_string(vpCount));
    check(gnCount == 9, "VpdCompiler GlobalNames", std::to_string(gnCount));
    check(paCount == 11, "VpdCompiler PhienAm", std::to_string(paCount));

    vp::VietPhraseEngine engine;
    bool loaded = engine.loadLayers(vpVpd.string(), gnVpd.string(), paVpd.string());
    check(loaded, "VietPhraseEngine loadLayers");
    check(engine.loadLuatNhan(lnTxt.string()) == 2, "LuatNhan loadFromFile");
    check(engine.loadT2S(t2sTxt.string()) == 4, "T2S loadFromFile");

    const uint32_t v2Flags = vp::ENGINE_USE_V2_VITERBI | vp::ENGINE_SYNTAX_REWRITE |
                             vp::ENGINE_DISAMBIGUATION | vp::ENGINE_LUAT_NHAN;

    // T2S conversion (Traditional -> Simplified)
    std::string simp = engine.toSimplified("林動長劍說");
    check(simp == "林动长剑说", "T2S Traditional to Simplified", simp);

    // Character-by-character Han-Viet (including Traditional input!)
    std::string hv = engine.toHanViet("林動山峰");
    check(hv == "lâm động sơn phong", "toHanViet per-char with T2S", hv);

    // Viterbi + SyntaxRewriter (的 inversion with adjective; sentence-start capitalization allowed)
    std::string out1 = engine.convertText("古老的山峰", v2Flags);
    check(contains(out1, "Ngọn núi cổ xưa") || contains(out1, "ngọn núi cổ xưa"), "SyntaxRewriter adj 的 inversion", out1);

    // GlobalName priority vs overlap (林动 vs 林中)
    std::string out2 = engine.convertText("林中林动", v2Flags);
    check(contains(out2, "Trong rừng") && contains(out2, "Lâm Động"), "Name overlap 林中 vs 林动", out2);

    // Disambiguation (道 -> nói before quote)
    std::string out3 = engine.convertText("他道:\"你好\"", v2Flags);
    check(contains(out3, "nói"), "Disambiguation 道 before quote", out3);

    // LuatNhan rule
    std::string out4 = engine.convertText("对林动说", v2Flags);
    check(contains(out4, "Nói với Lâm Động") || contains(out4, "nói với Lâm Động"), "LuatNhan 对{0}说", out4);

    // Anti-pollution guard: GlobalNames English/fandom entries (Energon, Talon) must NOT override VietPhrase
    std::string outPolluted1 = engine.convertText("能量和利爪", v2Flags);
    check(
        (contains(outPolluted1, "Năng lượng") || contains(outPolluted1, "năng lượng")) &&
        contains(outPolluted1, "lợi trảo") &&
        !contains(outPolluted1, "Energon") && !contains(outPolluted1, "Talon"),
        "Anti-pollution: 能量/利爪 prefer VietPhrase over Energon/Talon (V2)",
        outPolluted1
    );

    // Classic FMM mode must also enforce anti-pollution guard
    std::string outPollutedFmm = engine.convertText("能量利爪", vp::ENGINE_CLASSIC_FMM);
    check(
        (contains(outPollutedFmm, "Năng lượng") || contains(outPollutedFmm, "năng lượng")) &&
        contains(outPollutedFmm, "lợi trảo") &&
        !contains(outPollutedFmm, "Energon") && !contains(outPollutedFmm, "Talon"),
        "Anti-pollution: 能量/利爪 prefer VietPhrase over Energon/Talon (FMM)",
        outPollutedFmm
    );

    // Anti-pollution guard even when key is NOT in VietPhrase (PhienAm fallback beats Shirogane/Raven)
    std::string outPollutedPa = engine.convertText("白银渡鸦", v2Flags);
    check(
        !contains(outPollutedPa, "Shirogane") && !contains(outPollutedPa, "Raven") &&
        (contains(outPollutedPa, "Bạch ngân") || contains(outPollutedPa, "bạch ngân")) &&
        contains(outPollutedPa, "độ nha"),
        "Anti-pollution: 白银/渡鸦 block Shirogane/Raven even without VP entry",
        outPollutedPa
    );

    // Genuine unaccented Han-Viet GlobalName (罗峰=La Phong) must still be preserved!
    std::string outLaPhong = engine.convertText("罗峰回来", v2Flags);
    check(contains(outLaPhong, "La Phong"), "Genuine unaccented Han-Viet GlobalName 罗峰=La Phong preserved", outLaPhong);

    // Pipe-separated GlobalName picks primary Vietnamese sense without raw '|'
    std::string outPipe = engine.convertText("火影回来", v2Flags);
    check(contains(outPipe, "Hỏa Ảnh") && !contains(outPipe, "|") && !contains(outPipe, "Naruto"),
          "Pipe-separated GlobalName 火影=Hỏa Ảnh|Naruto takes primary sense", outPipe);

    // Markup-corrupted GlobalName ({Bạo Quân}) rejected in favor of VietPhrase
    std::string outMarkup = engine.convertText("暴君回来", v2Flags);
    check(!contains(outMarkup, "{") && (contains(outMarkup, "Bạo quân") || contains(outMarkup, "bạo quân")),
          "Markup-corrupted GlobalName {Bạo Quân} rejected", outMarkup);

    // StoryNames override ALWAYS wins even for polluted key or custom English name
    engine.setStoryNames({{"林动", "Lâm Đổng Test"}, {"能量", "Năng Lượng Test"}, {"利爪", "Talon Custom"}});
    std::string out5 = engine.convertText("林动回来", v2Flags);
    check(contains(out5, "Lâm Đổng Test"), "StoryNames override 林动", out5);
    std::string outStoryEnergy = engine.convertText("能量与利爪", v2Flags);
    check(contains(outStoryEnergy, "Năng Lượng Test") && contains(outStoryEnergy, "Talon Custom"),
          "StoryNames ALWAYS wins (both Vietnamese and explicit user English)", outStoryEnergy);

    // Restore clean StoryNames before syntax/lockNames/aligned checks
    engine.clearStoryNames();
    engine.setStoryNames({{"林动", "Lâm Đổng Test"}});

    // Compound 的时候 token (宗主回来的时候 -> Khi tông chủ trở về)
    std::string outWhen = engine.convertText("宗主回来的时候", v2Flags);
    check(contains(outWhen, "Khi tông chủ trở về"), "Compound 回来的时候 moves khi to clause start", outWhen);

    // Clause-final 道 after 2+ char verb (挑衅道 -> khiêu khích nói) & unit 米 after numeral (五六米 -> năm sáu mét)
    std::string outDao = engine.convertText("挑衅道", v2Flags);
    check(contains(outDao, "nói") && !contains(outDao, "đạo"), "Clause-final 挑衅道 disambiguates to nói", outDao);
    std::string outMet = engine.convertText("五六米", v2Flags);
    check(contains(outMet, "mét") && !contains(outMet, "gạo"), "Numeral + 米 disambiguates to mét", outMet);

    // Descriptive adjective 半透明 + 的 + 利爪 -> lợi trảo bán trong suốt (no broken 'của'), and 被撕裂的细微扭曲 avoids broken inversion
    std::string outClaw = engine.convertText("半透明的利爪", v2Flags);
    check(contains(outClaw, "lợi trảo bán trong suốt") || contains(outClaw, "Lợi trảo bán trong suốt"),
          "半透明的利爪 inverts cleanly without của", outClaw);
    std::string outPassive = engine.convertText("被撕裂的细微扭曲", v2Flags);
    check(!contains(outPassive, "rất nhỏ của xé rách"), "Passive 被撕裂的细微扭曲 avoids broken inversion", outPassive);

    // Name locking placeholders
    auto locked = engine.lockNames("林动在青云宗");
    check(contains(locked.lockedText, "[VP_N0]") && locked.bindings.size() >= 2, "lockNames placeholders", locked.lockedText);

    // Aligned JSON output sanity
    auto aligned = engine.convertAligned("林动在青云宗", v2Flags);
    check(!aligned.text.empty() && !aligned.spans.empty(), "convertAligned spans non-empty", aligned.text);

    // Clean up temporary files
    std::error_code ec;
    fs::remove_all(dir, ec);

    std::printf("SUMMARY pass=%d fail=%d\n", gPassed, gFailed);
    return gFailed == 0 ? 0 : 1;
}
