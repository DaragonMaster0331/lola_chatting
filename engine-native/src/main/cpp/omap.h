// Insertion-ordered string map (Kotlin's LinkedHashMap / mutableMapOf / groupBy / JSON objects).
#pragma once

#include <unordered_map>
#include <utility>
#include <vector>

#include "text.h"

namespace lola {

template <class V>
class OMap {
public:
    using Item = std::pair<U, V>;

    const V* get(const U& k) const {
        auto it = index_.find(k);
        return it == index_.end() ? nullptr : &items_[it->second].second;
    }
    V* get(const U& k) {
        auto it = index_.find(k);
        return it == index_.end() ? nullptr : &items_[it->second].second;
    }
    bool contains(const U& k) const { return index_.count(k) != 0; }

    /** Kotlin map[k] = v: replaces the value in place, or appends a new entry. */
    void put(const U& k, V v) {
        auto it = index_.find(k);
        if (it != index_.end()) {
            items_[it->second].second = std::move(v);
        } else {
            index_.emplace(k, items_.size());
            items_.emplace_back(k, std::move(v));
        }
    }

    /** getOrPut with a default-constructed value. */
    V& operator[](const U& k) {
        auto it = index_.find(k);
        if (it != index_.end()) return items_[it->second].second;
        index_.emplace(k, items_.size());
        items_.emplace_back(k, V());
        return items_.back().second;
    }

    bool remove(const U& k) {
        auto it = index_.find(k);
        if (it == index_.end()) return false;
        size_t pos = it->second;
        items_.erase(items_.begin() + static_cast<std::ptrdiff_t>(pos));
        index_.erase(it);
        for (auto& e : index_) if (e.second > pos) e.second--;
        return true;
    }

    size_t size() const { return items_.size(); }
    bool empty() const { return items_.empty(); }
    void clear() { items_.clear(); index_.clear(); }
    typename std::vector<Item>::const_iterator begin() const { return items_.begin(); }
    typename std::vector<Item>::const_iterator end() const { return items_.end(); }
    const std::vector<Item>& items() const { return items_; }

private:
    std::vector<Item> items_;
    std::unordered_map<U, size_t> index_;
};

}  // namespace lola
