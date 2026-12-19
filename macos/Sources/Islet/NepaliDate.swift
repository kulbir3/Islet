import Foundation

/// Dates in Nepal's Bikram Sambat calendar, for the island's date. Its months don't follow a rule:
/// each year's lengths are set by the calendar committee, so they come from the published table
/// (2070 to 2100 BS, 2013 to 2044 AD, from the open-source nepali-datetime project),
/// counted from 1 Baisakh 2070 = 14 April 2013. Same table the Windows version uses.
enum NepaliDate {
    private static let firstYear = 2070

    private static let calendar: Calendar = {
        var c = Calendar(identifier: .gregorian)
        c.timeZone = .current
        return c
    }()

    private static let firstDay: Date = {
        var parts = DateComponents()
        parts.year = 2013
        parts.month = 4
        parts.day = 14
        return calendar.date(from: parts) ?? .distantPast
    }()

    // Days in each month, Baisakh to Chaitra, year by year from 2070 BS
    private static let monthLengths: [[Int]] = [
        [31, 31, 31, 32, 31, 31, 29, 30, 30, 29, 30, 30],
        [31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30],
        [31, 32, 31, 32, 31, 30, 30, 29, 30, 29, 30, 30],
        [31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 31],
        [31, 31, 31, 32, 31, 31, 30, 29, 30, 29, 30, 30],
        [31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30],
        [31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 30],
        [31, 32, 31, 32, 31, 30, 30, 30, 29, 30, 29, 31],
        [31, 31, 31, 32, 31, 31, 30, 29, 30, 29, 30, 30],
        [31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30],
        [31, 32, 31, 32, 31, 30, 30, 30, 29, 29, 30, 30],
        [31, 32, 31, 32, 31, 30, 30, 30, 29, 30, 29, 31],
        [31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30],
        [31, 31, 32, 31, 31, 31, 30, 29, 30, 29, 30, 30],
        [31, 31, 32, 31, 31, 30, 30, 30, 29, 30, 30, 30],
        [31, 32, 31, 32, 30, 31, 30, 30, 29, 30, 30, 30],
        [30, 32, 31, 32, 31, 30, 30, 30, 29, 30, 30, 30],
        [31, 31, 32, 31, 31, 31, 30, 29, 30, 30, 30, 30],
        [30, 31, 32, 32, 30, 31, 30, 30, 29, 30, 30, 30],
        [30, 32, 31, 32, 31, 30, 30, 30, 29, 30, 30, 30],
        [30, 32, 31, 32, 31, 30, 30, 30, 29, 30, 30, 30],
        [31, 31, 32, 31, 31, 31, 30, 30, 29, 30, 30, 30],
        [30, 31, 32, 32, 31, 30, 30, 30, 29, 30, 30, 30],
        [30, 32, 31, 32, 31, 30, 30, 30, 29, 30, 30, 30],
        [31, 31, 32, 31, 31, 30, 30, 30, 29, 30, 30, 30],
        [31, 31, 32, 31, 31, 31, 30, 29, 30, 30, 30, 30],
        [30, 31, 32, 32, 31, 30, 30, 29, 30, 29, 30, 30],
        [31, 32, 31, 32, 31, 30, 30, 30, 29, 30, 30, 30],
        [31, 31, 32, 31, 31, 31, 29, 30, 29, 30, 29, 31],
        [31, 31, 32, 31, 31, 31, 30, 29, 29, 30, 30, 30],
        [31, 32, 31, 32, 30, 31, 30, 29, 30, 29, 30, 30]
    ]

    private static let months = ["Baisakh", "Jestha", "Asar", "Shrawan", "Bhadra", "Asoj",
                                 "Kartik", "Mangsir", "Poush", "Magh", "Falgun", "Chaitra"]
    private static let monthsNepali = ["बैशाख", "जेठ", "असार", "साउन", "भदौ", "असोज",
                                       "कात्तिक", "मंसिर", "पुस", "माघ", "फागुन", "चैत"]
    private static let weekdaysNepali = ["आइतबार", "सोमबार", "मंगलबार", "बुधबार", "बिहिबार", "शुक्रबार", "शनिबार"]

    /// The Bikram Sambat year, month (1 to 12) and day of a date, or nil outside the table.
    static func from(_ date: Date) -> (year: Int, month: Int, day: Int)? {
        let start = calendar.startOfDay(for: date)
        var days = calendar.dateComponents([.day], from: firstDay, to: start).day ?? -1
        if days < 0 { return nil }

        for (y, lengths) in monthLengths.enumerated() {
            for (m, length) in lengths.enumerated() {
                if days < length { return (firstYear + y, m + 1, days + 1) }
                days -= length
            }
        }
        return nil
    }

    /// "Kartik 29", or in Nepali "कात्तिक २९"; nil outside the table.
    static func monthDay(_ date: Date, inNepali: Bool) -> String? {
        guard let bs = from(date) else { return nil }
        return inNepali ? "\(monthsNepali[bs.month - 1]) \(digits(bs.day))" : "\(months[bs.month - 1]) \(bs.day)"
    }

    /// "Sunday, Kartik 29", or "आइतबार, कात्तिक २९".
    static func long(_ date: Date, inNepali: Bool) -> String? {
        guard let monthDay = monthDay(date, inNepali: inNepali) else { return nil }
        let weekday = calendar.component(.weekday, from: date) - 1   // Sunday is 0
        let name = inNepali ? weekdaysNepali[weekday] : englishWeekday.string(from: date)
        return "\(name), \(monthDay)"
    }

    /// Numbers in Devanagari digits: 29 → २९.
    static func digits(_ number: Int) -> String {
        let zero: UInt32 = 0x0966   // ०
        return String(String(number).unicodeScalars.compactMap { scalar -> Character? in
            guard let d = Int(String(scalar)), let u = UnicodeScalar(zero + UInt32(d)) else { return nil }
            return Character(u)
        })
    }

    private static let englishWeekday: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US")
        f.dateFormat = "EEEE"
        return f
    }()
}
