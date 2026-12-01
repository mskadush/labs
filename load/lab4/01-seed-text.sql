-- Lab 4 step 0: realistic notes and the merchant names. The 0 * d.id makes the subquery run once per row.
UPDATE disputes d SET notes = (
  SELECT string_agg(w, ' ') FROM (
    SELECT (ARRAY['refund','duplicate','charge','flight','cancelled','delayed','hotel','never',
                  'arrived','damaged','fraud','card','stolen','subscription','renewal','double',
                  'billed','wrong','amount','merchant'])[1 + floor(random() * 20)::int] AS w
    FROM generate_series(1, 8 + 0 * d.id)) x);

TRUNCATE merchants;
INSERT INTO merchants
SELECT i, (ARRAY['Sky','Blue','Cape','Table','Ocean','Metro','Sun','Lion'])[1 + i % 8] || ' ' ||
          (ARRAY['Air','Mart','Foods','Travel','Telecom','Pay','Books','Fuel'])[1 + (i / 8) % 8] || ' ' || i
FROM generate_series(0, 4999) i;
ANALYZE;
