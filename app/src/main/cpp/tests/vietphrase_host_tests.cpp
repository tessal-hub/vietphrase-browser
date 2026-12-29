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
    );

    writeUtf8File(
        gnTxt,
        "林动=Lâm Động\n"
        "青云宗=Thanh Vân Tông\n"
    );

    writeUtf8File(
        paTxt,
        "林=lâm\n"
        "动=động\n"
        "中=trung\n"
        "山=sơn\n"
        "峰=phong\n"
        "剑=kiếm\n"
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

    check(vpCount >= 20, "VpdCompiler VietPhrase", std::to_string(vpCount));
    check(gnCount == 2, "VpdCompiler GlobalNames", std::to_string(gnCount));
    check(paCount == 6, "VpdCompiler PhienAm", std::to_string(paCount));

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

    // StoryNames override
    engine.setStoryNames({{"林动", "Lâm Đổng Test"}});
    std::string out5 = engine.convertText("林动回来", v2Flags);
    check(contains(out5, "Lâm Đổng Test"), "StoryNames override", out5);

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
