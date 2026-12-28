#pragma once

#include "libslic3r/FilamentMixer.hpp"
#include "libslic3r/PrintConfig.hpp"
#include "libslic3r/TriangleSelector.hpp"
#include <charconv>
#include <numeric>
#include <stdexcept>
#include <string_view>

namespace sapil {

// The Android wire format uses one-based physical IDs. Mainline represents
// each recipe as an additional slot after the complete physical palette.
inline void applyMainlineMix(Slic3r::DynamicPrintConfig& cfg, const std::string& recipe,
                             std::vector<size_t>& sources)
{
    using namespace Slic3r;
    if (recipe.empty()) return;
    auto invalid = [] { throw std::invalid_argument("Invalid ColorMix recipe or physical tool assignment"); };
    auto split = [](std::string_view text, char separator) {
        std::vector<std::string_view> parts;
        for (;;) {
            const auto end = text.find(separator);
            parts.push_back(text.substr(0, end));
            if (end == text.npos) return parts;
            text.remove_prefix(end + 1);
        }
    };
    auto number = [&](std::string_view token, int maximum) {
        int value = 0;
        const auto end = token.data() + token.size();
        const auto parsed = std::from_chars(token.data(), end, value);
        if (parsed.ec != std::errc{} || parsed.ptr != end || value < 0 || value > maximum) invalid();
        return value;
    };
    const auto physical = sources.size();
    const auto rows = split(recipe, ';');
    const auto count = physical + rows.size();
    if (count > size_t(EnforcerBlockerType::ExtruderMax)) invalid();
    resize_mixed_filament_metadata(cfg, 0, count);
    cfg.set_key_value("enable_mixed_color_sublayer", new ConfigOptionBool(false));
    for (size_t i = 0; i < rows.size(); ++i) {
        const auto fields = split(rows[i], ',');
        std::vector<unsigned> ids;
        std::vector<int> weights;
        auto add = [&](std::string_view id) {
            const unsigned tool = number(id, int(physical));
            if (!tool || std::find(ids.begin(), ids.end(), tool) != ids.end()) invalid();
            ids.push_back(tool);
        };
        if (rows[i].find('|') != std::string_view::npos) {
            // Older embedded projects store id:weight pairs followed by
            // enabled and two reserved fields. Preserve their original text.
            const auto parts = split(rows[i], '|');
            if (parts.size() != 4 || parts[1] != "1" || parts[2] != "0" || parts[3] != "0") invalid();
            for (const auto pair : split(parts.front(), ',')) {
                const auto entry = split(pair, ':');
                if (entry.size() != 2) invalid();
                add(entry[0]);
                weights.push_back(number(entry[1], 100));
            }
        } else if ((fields.size() != 4 && fields.size() < 6) || fields[2] != "1") invalid();
        for (size_t j = 6; j < fields.size(); ++j) {
            const auto token = fields[j];
            if (token.size() < 2) continue;
            const auto data = token.substr(1);
            if (token.front() == 'g') {
                if (data.find('/') != data.npos)
                    for (auto id : split(data, '/')) add(id);
                else
                    for (size_t k = 0; k < data.size(); ++k) add(data.substr(k, 1));
            } else if (token.front() == 'w') {
                for (auto w : split(data, '/')) weights.push_back(number(w, 100));
            }
        }
        if (ids.empty()) { add(fields[0]); add(fields[1]); }
        if (weights.empty() && ids.size() == 2) {
            const int b = number(fields[fields.size() == 4 ? 3 : 4], 100);
            weights = {100 - b, b};
        }
        if (ids.size() < 2 || ids.size() > 4 || weights.size() != ids.size() ||
            std::none_of(weights.begin(), weights.end(), [](int w) { return w > 0; })) invalid();
        const auto slot = physical + i;
        sources.push_back(ids.front() - 1);
        cfg.option<ConfigOptionBools>("filament_is_mixed")->values[slot] = true;
        cfg.option<ConfigOptionStrings>("filament_mixed_components")->values[slot] = format_mixed_components(ids);
        cfg.option<ConfigOptionStrings>("filament_mixed_sublayer_ratios")->values[slot] = format_mixed_ratios(weights);
    }
}

inline bool usesMaterialBeyondPalette(const Slic3r::Model& model, size_t slots, bool fold_h2c)
{
    for (const auto* object : model.objects)
        for (const auto* volume : object->volumes) {
            if (volume->extruder_id() > int(slots)) return true;
            const auto& used = volume->mmu_segmentation_facets.get_data().used_states;
            for (size_t i = slots + 1; i < used.size(); ++i)
                if (used[i] && (!fold_h2c || Slic3r::TriangleSelector::h2c_channel(i) > slots))
                    return true;
        }
    return false;
}

inline void configureMainlineTools(Slic3r::DynamicPrintConfig& cfg, const std::string& target,
                                   const Slic3r::DynamicPrintConfig& project,
                                   const Slic3r::Model& model, bool explicitRecipe)
{
    using namespace Slic3r;
    const auto physical = cfg.option<ConfigOptionFloats>("filament_diameter")->size();
    const bool u1 = target == "SNAPMAKER_U1";
    const bool semm = cfg.option<ConfigOptionBool>("single_extruder_multi_material")->value;
    auto& nozzles = cfg.option<ConfigOptionFloats>("nozzle_diameter")->values;
    if (semm || target == "BAMBU_H2D") {
        const size_t count = semm ? 1 : 2;
        if (nozzles.size() < count) throw std::invalid_argument("Missing physical nozzle");
        nozzles.resize(count);
        cfg.option<ConfigOptionPoints>("extruder_offset")->values.resize(count, Vec2d(0, 0));
    }
    const auto heads = nozzles.size();
    if (!physical || !heads) throw std::invalid_argument("Missing filament or nozzle");
    std::vector<size_t> sources(physical);
    std::iota(sources.begin(), sources.end(), 0);
    if (const auto* mix = cfg.option<ConfigOptionString>("mixed_filament_definitions")) {
        // Desktop projects can carry an unused library of every pairwise
        // blend. Preserve the library without inventing six temperature slots.
        if (!mix->value.empty() && (explicitRecipe || usesMaterialBeyondPalette(model, physical, false)))
            applyMainlineMix(cfg, mix->value, sources);
    }
    const auto n = sources.size();
    // Print::apply normalizes invalid assignments and drops out-of-range
    // paint. Check the completed palette first, using its exact alias rules.
    const auto* mixed = cfg.option<ConfigOptionBools>("filament_is_mixed");
    const bool has_mixes = mixed && has_any_mixed_filament(mixed->values);
    const bool fold_h2c = TriangleSelector::use_h2c_aliases(n, has_mixes);
    if (usesMaterialBeyondPalette(model, n, fold_h2c)) {
        // ProfileEmbedder can intentionally target fewer tools than the source
        // (e.g. a painted project on single-nozzle Marlin). In that case the
        // source IDs are not direct tool assignments. Keep Orca's compact
        // projection, but never apply that fallback to a virtual recipe.
        const auto* marker = project.option<ConfigOptionString>("snapmaker_authored_profile");
        const bool embedded_target = marker && marker->value == "1";
        const bool single_generic = n == 1 && heads == 1 && target.rfind("GENERIC", 0) == 0 &&
                                    project.has("filament_colour");
        // H2D imports can carry a desktop library of pairwise blends in the
        // incoming recipe string. The Bambu path projects source paint onto
        // AMS channels and does not install that library as virtual tools.
        const bool h2d_projection = target == "BAMBU_H2D" && model.is_mm_painted() && n == physical;
        if (has_mixes || (!h2d_projection && (explicitRecipe || (!embedded_target && !single_generic))))
            throw std::invalid_argument("Model or paint tool exceeds the selected filament palette (" +
                target + ", " + std::to_string(physical) + " physical, " + std::to_string(n - physical) +
                " virtual, " + (model.is_mm_painted() ? "painted" : "unpainted") + ")");
        SAPIL_LOGW("Project contains source material IDs outside its %zu-slot target", n);
    }
    const auto* support = cfg.option<ConfigOptionBool>("enable_support");
    const auto* raft = cfg.option<ConfigOptionInt>("raft_layers");
    if ((support && support->value) || (raft && raft->value > 0)) {
        for (const char* key : {"support_filament", "support_interface_filament"}) {
            const auto* tool = cfg.option<ConfigOptionInt>(key);
            if (tool && (tool->value < 0 || size_t(tool->value) > physical))
                throw std::invalid_argument("Support tool exceeds the selected physical filament count");
        }
    }
    if (n == 1 && heads == 1) return;
    const bool h2d = target == "BAMBU_H2D";
    if (!semm && !h2d && physical > heads)
        throw std::invalid_argument("An explicit filament-to-nozzle assignment is required for this project");
    if (u1 && !semm)
        cfg.set_key_value("wipe_tower_type", new ConfigOptionEnum<WipeTowerType>(WipeTowerType::Type2));

    // Android exports one variant per filament. Without explicit column IDs
    // mainline resolves every tool's temperature through the first column.
    std::vector<int> columns(n), mapping(n);
    std::iota(columns.begin(), columns.end(), 1);
    for (size_t i = 0; i < n; ++i) {
        // Match BambuH2DGcodeTransformer's preferred alternating map,
        // starting on master nozzle 2. Packaging checks actual XY reach
        // and applies the user's final assignments to the generated paths.
        mapping[i] = semm ? 1 : h2d ? 2 - int(sources[i] % 2) : int(sources[i]) + 1;
    }
    // Bambu projects may carry standard and high-flow columns for a subset
    // of their filaments. Use the project's IDs before replacing them with
    // the Android one-column-per-slot layout. Leave explicit overrides alone.
    const auto* ids = project.option<ConfigOptionInts>("filament_self_index");
    const auto* variants = project.option<ConfigOptionStrings>("filament_extruder_variant");
    if ((u1 || h2d) && ids && variants && ids->size() > physical && ids->size() == variants->size()) {
        std::vector<size_t> standard(physical, ids->size());
        for (size_t i = 0; i < ids->size(); ++i) {
            const int id = ids->values[i];
            if (id > 0 && size_t(id) <= physical && variants->values[i] == "Direct Drive Standard")
                standard[id - 1] = i;
        }
        if (std::find(standard.begin(), standard.end(), ids->size()) == standard.end()) {
            auto keys = filament_options_with_variant;
            keys.insert("nozzle_temperature");
            keys.insert("nozzle_temperature_initial_layer");
            for (const auto& key : keys) {
                auto* opt = cfg.option(key);
                if (!opt || !opt->is_vector()) continue;
                auto* vec = static_cast<ConfigOptionVectorBase*>(opt);
                if (vec->size() != ids->size()) continue;
                std::unique_ptr<ConfigOption> original(vec->clone());
                for (size_t i = 0; i < physical; ++i) vec->set_at(original.get(), i, standard[i]);
                vec->resize(physical);
            }
        }
    }
    for (const char* key : {"nozzle_temperature", "nozzle_temperature_initial_layer"}) {
        auto& temps = cfg.option<ConfigOptionInts>(key)->values;
        // Retargeted H2D projects may omit the source variant names. A
        // standard/high-flow pair is unambiguous only when both agree.
        if (h2d && temps.size() == 2 * physical) {
            for (size_t i = 0; i < physical; ++i) {
                if (temps[2 * i] != temps[2 * i + 1])
                    throw std::invalid_argument("Ambiguous H2D temperature variants");
                temps[i] = temps[2 * i];
            }
            temps.resize(physical);
        }
        // A project authored for a wider target can be sliced with fewer
        // tools. Only discard unaddressable trailing columns on flat tables.
        if (temps.size() > physical && ((u1 && (!ids || ids->size() <= 1)) ||
                std::adjacent_find(temps.begin(), temps.end(), std::not_equal_to<int>()) == temps.end()))
            temps.resize(physical);
        if (temps.empty() || temps.size() > physical)
            throw std::invalid_argument("Ambiguous nozzle temperature columns");
        temps.resize(physical, temps.back());
    }
    cfg.set_key_value("filament_map_mode", new ConfigOptionEnum<FilamentMapMode>(fmmManual));
    cfg.set_key_value("filament_map", new ConfigOptionInts(mapping));
    cfg.set_key_value("filament_self_index", new ConfigOptionInts(columns));
    ensure_filament_variant_columns(cfg, n);
    for (const auto& key : filament_options_with_variant) {
        auto* opt = cfg.option(key);
        if (!opt || !opt->is_vector()) continue;
        auto* vec = static_cast<ConfigOptionVectorBase*>(opt);
        if (vec->size() != physical && vec->size() != 1) continue;
        vec->resize(n);
        for (size_t i = physical; i < n; ++i) vec->set_at(vec, i, sources[i]);
    }
    cfg.option<ConfigOptionStrings>("filament_colour")->values.resize(n, "#FFFFFF");
    cfg.option<ConfigOptionFloats>("filament_diameter")->values.resize(n, 1.75);

    // Older project files share a single purge table across nozzles.
    // Retain per-head values when they already exist in the source.
    auto& matrix = cfg.option<ConfigOptionFloats>("flush_volumes_matrix")->values;
    const auto block = physical * physical;
    std::vector<double> expanded(heads * n * n);
    for (size_t h = 0; h < heads; ++h)
        for (size_t from = 0; from < n; ++from)
            for (size_t to = 0; to < n; ++to) {
                const auto index = (matrix.size() == heads * block ? h * block : 0)
                    + sources[from] * physical + sources[to];
                expanded[(h * n + from) * n + to] = index < matrix.size()
                    ? matrix[index] : (from == to ? 0.0 : 140.0);
            }
    matrix.swap(expanded);
    for (const char* key : {"flush_multiplier", "flush_multiplier_fast"}) {
        auto& values = cfg.option<ConfigOptionFloats>(key)->values;
        values.resize(heads, values.empty() ? 1.0 : values.front());
    }
}
} // namespace sapil
