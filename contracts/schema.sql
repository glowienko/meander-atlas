CREATE EXTENSION IF NOT EXISTS fuzzystrmatch;
CREATE EXTENSION IF NOT EXISTS pg_trgm;
CREATE EXTENSION IF NOT EXISTS postgis;
CREATE TABLE public.cities (
geoname_id bigint NOT NULL,
name text NOT NULL,
asciiname text NOT NULL,
country_code text NOT NULL,
admin1_code text,
lat double precision NOT NULL,
lng double precision NOT NULL,
population integer DEFAULT 0 NOT NULL,
geom public.geometry(Point,4326) NOT NULL
);
CREATE TABLE public.event_publication (
id uuid NOT NULL,
listener_id text NOT NULL,
event_type text NOT NULL,
serialized_event text NOT NULL,
publication_date timestamp with time zone NOT NULL,
completion_date timestamp with time zone,
status text,
completion_attempts integer,
last_resubmission_date timestamp with time zone
);
CREATE TABLE public.import_batches (
id uuid NOT NULL,
user_id uuid NOT NULL,
google_account text NOT NULL,
content_sha256 text NOT NULL,
source_type text NOT NULL,
status text NOT NULL,
record_count integer DEFAULT 0 NOT NULL,
started_at timestamp with time zone DEFAULT now() NOT NULL,
completed_at timestamp with time zone,
CONSTRAINT import_batches_record_count_check CHECK ((record_count >= 0)),
CONSTRAINT import_batches_source_type_check CHECK ((source_type = ANY (ARRAY['LOCAL_DIRECTORY'::text, 'WEB_UPLOAD'::text, 'GOOGLE_DRIVE'::text]))),
CONSTRAINT import_batches_status_check CHECK ((status = ANY (ARRAY['RUNNING'::text, 'COMPLETED'::text, 'FAILED'::text])))
);
CREATE TABLE public.import_records (
id uuid NOT NULL,
batch_id uuid NOT NULL,
user_id uuid NOT NULL,
google_account text NOT NULL,
record_type text NOT NULL,
source_file text NOT NULL,
raw_title text,
raw_url text,
google_place_id text,
google_cid bigint,
geom public.geometry(Point,4326),
observed_at timestamp with time zone,
payload_json jsonb NOT NULL,
created_at timestamp with time zone DEFAULT now() NOT NULL,
CONSTRAINT import_records_record_type_check CHECK ((record_type = ANY (ARRAY['SAVED_CSV'::text, 'STARRED_GEOJSON'::text, 'REVIEW_GEOJSON'::text, 'TIMELINE_VISIT'::text])))
);
CREATE TABLE public.list_preferences (
user_id uuid NOT NULL,
list_name text NOT NULL,
color_hex text,
hidden boolean DEFAULT false NOT NULL,
updated_at timestamp with time zone DEFAULT now() NOT NULL,
CONSTRAINT list_preferences_color_hex_format CHECK (((color_hex IS NULL) OR (color_hex ~ '^#[0-9A-Fa-f]{6}$'::text)))
);
CREATE TABLE public.place_memberships (
id uuid NOT NULL,
place_id uuid NOT NULL,
user_id uuid NOT NULL,
list_name text NOT NULL,
list_kind text NOT NULL,
note text,
tags text,
source_url text,
saved_at timestamp with time zone,
CONSTRAINT place_memberships_list_kind_check CHECK ((list_kind = ANY (ARRAY['STARRED'::text, 'FAVORITE'::text, 'WANT_TO_GO'::text, 'CUSTOM'::text, 'REVIEW'::text])))
);
CREATE TABLE public.place_visit_state (
place_id uuid NOT NULL,
user_id uuid NOT NULL,
status text NOT NULL,
source text,
visit_count integer DEFAULT 0 NOT NULL,
first_visited_at timestamp with time zone,
last_visited_at timestamp with time zone,
updated_at timestamp with time zone DEFAULT now() NOT NULL,
CONSTRAINT place_visit_state_check CHECK ((((status = 'UNVISITED'::text) AND (visit_count = 0) AND (first_visited_at IS NULL) AND (last_visited_at IS NULL)) OR ((status = 'NEEDS_TRIAGE'::text) AND (source IS NOT NULL)) OR ((status = 'VISITED'::text) AND (source IS NOT NULL) AND (visit_count >= 1)))),
CONSTRAINT place_visit_state_source_check CHECK ((source = ANY (ARRAY['TIMELINE'::text, 'REVIEW'::text, 'MANUAL_SINGLE'::text, 'MANUAL_BULK'::text]))),
CONSTRAINT place_visit_state_status_check CHECK ((status = ANY (ARRAY['UNVISITED'::text, 'VISITED'::text, 'NEEDS_TRIAGE'::text]))),
CONSTRAINT place_visit_state_visit_count_check CHECK ((visit_count >= 0))
);
CREATE TABLE public.places (
id uuid NOT NULL,
user_id uuid NOT NULL,
canonical_name text NOT NULL,
geom public.geometry(Point,4326),
coord_source text,
coord_expires_at timestamp with time zone,
google_place_id text,
google_cid bigint,
osm_id text,
overture_id text,
category text NOT NULL,
subcategory text,
category_source text NOT NULL,
derived_role text NOT NULL,
country_code text,
admin1_id uuid,
city_name text,
opening_hours_json jsonb,
photo_url text,
created_at timestamp with time zone DEFAULT now() NOT NULL,
updated_at timestamp with time zone DEFAULT now() NOT NULL,
personal_note text,
CONSTRAINT places_category_check CHECK ((category = ANY (ARRAY['RESTAURANT'::text, 'CAFE_BAR'::text, 'HOTEL'::text, 'MUSEUM'::text, 'LANDMARK'::text, 'SACRAL'::text, 'MOUNTAIN'::text, 'WATER'::text, 'NATURE_PARK'::text, 'VIEWPOINT'::text, 'GROCERIES'::text, 'PHARMACY'::text, 'RESTROOM'::text, 'TRANSPORT'::text, 'PARKING'::text, 'SHOPPING'::text, 'UNCATEGORIZED'::text]))),
CONSTRAINT places_category_source_check CHECK ((category_source = ANY (ARRAY['HEURISTIC'::text, 'OPEN_CATALOG'::text, 'MANUAL'::text]))),
CONSTRAINT places_check CHECK (((coord_source IS DISTINCT FROM 'GOOGLE_TEMP'::text) OR (coord_expires_at IS NOT NULL))),
CONSTRAINT places_coord_source_check CHECK ((coord_source = ANY (ARRAY['TAKEOUT'::text, 'TAKEOUT_S2_APPROX'::text, 'TIMELINE'::text, 'OPEN_CATALOG'::text, 'GOOGLE_TEMP'::text]))),
CONSTRAINT places_derived_role_check CHECK ((derived_role = ANY (ARRAY['PREFERRED_HOTEL'::text, 'MUST_SEE'::text, 'FAVORITE'::text, 'BACKLOG'::text])))
);
CREATE TABLE public.region_boundaries (
id uuid NOT NULL,
region_level text NOT NULL,
code text NOT NULL,
country_code text NOT NULL,
name text NOT NULL,
geom public.geometry(MultiPolygon,4326) NOT NULL,
simplified_geom public.geometry(MultiPolygon,4326) NOT NULL,
focus_min_lng double precision,
focus_min_lat double precision,
focus_max_lng double precision,
focus_max_lat double precision,
CONSTRAINT region_boundaries_region_level_check CHECK ((region_level = ANY (ARRAY['COUNTRY'::text, 'ADMIN1'::text, 'CITY'::text])))
);
CREATE TABLE public.resolution_jobs (
id uuid NOT NULL,
user_id uuid NOT NULL,
import_record_id uuid,
place_id uuid,
job_type text NOT NULL,
status text NOT NULL,
attempts integer DEFAULT 0 NOT NULL,
last_error text,
next_run_at timestamp with time zone DEFAULT now() NOT NULL,
created_at timestamp with time zone DEFAULT now() NOT NULL,
updated_at timestamp with time zone DEFAULT now() NOT NULL,
outcome text,
CONSTRAINT resolution_jobs_attempts_check CHECK ((attempts >= 0)),
CONSTRAINT resolution_jobs_job_type_check CHECK ((job_type = ANY (ARRAY['COORDINATE_LOOKUP'::text, 'OPEN_CATALOG_ENRICH'::text]))),
CONSTRAINT resolution_jobs_outcome_check CHECK (((outcome IS NULL) OR (outcome = ANY (ARRAY['MATCHED'::text, 'NO_MATCH'::text, 'TRANSPORT_FAILURE'::text, 'INVALID_INPUT'::text])))),
CONSTRAINT resolution_jobs_status_check CHECK ((status = ANY (ARRAY['PENDING'::text, 'IN_PROGRESS'::text, 'COMPLETED'::text, 'FAILED'::text, 'SKIPPED'::text])))
);
ALTER TABLE ONLY public.cities ADD CONSTRAINT cities_pkey PRIMARY KEY (geoname_id);
ALTER TABLE ONLY public.event_publication ADD CONSTRAINT event_publication_pkey PRIMARY KEY (id);
ALTER TABLE ONLY public.import_batches ADD CONSTRAINT import_batches_pkey PRIMARY KEY (id);
ALTER TABLE ONLY public.import_batches ADD CONSTRAINT import_batches_user_id_google_account_content_sha256_key UNIQUE (user_id, google_account, content_sha256);
ALTER TABLE ONLY public.import_records ADD CONSTRAINT import_records_batch_id_fkey FOREIGN KEY (batch_id) REFERENCES public.import_batches(id) ON DELETE CASCADE;
ALTER TABLE ONLY public.import_records ADD CONSTRAINT import_records_pkey PRIMARY KEY (id);
ALTER TABLE ONLY public.list_preferences ADD CONSTRAINT list_preferences_pkey PRIMARY KEY (user_id, list_name);
ALTER TABLE ONLY public.place_memberships ADD CONSTRAINT place_memberships_pkey PRIMARY KEY (id);
ALTER TABLE ONLY public.place_memberships ADD CONSTRAINT place_memberships_place_id_fkey FOREIGN KEY (place_id) REFERENCES public.places(id) ON DELETE CASCADE;
ALTER TABLE ONLY public.place_memberships ADD CONSTRAINT place_memberships_place_id_list_name_key UNIQUE (place_id, list_name);
ALTER TABLE ONLY public.place_visit_state ADD CONSTRAINT place_visit_state_pkey PRIMARY KEY (place_id);
ALTER TABLE ONLY public.place_visit_state ADD CONSTRAINT place_visit_state_place_id_fkey FOREIGN KEY (place_id) REFERENCES public.places(id) ON DELETE CASCADE;
ALTER TABLE ONLY public.places ADD CONSTRAINT places_admin1_id_fkey FOREIGN KEY (admin1_id) REFERENCES public.region_boundaries(id);
ALTER TABLE ONLY public.places ADD CONSTRAINT places_pkey PRIMARY KEY (id);
ALTER TABLE ONLY public.region_boundaries ADD CONSTRAINT region_boundaries_pkey PRIMARY KEY (id);
ALTER TABLE ONLY public.region_boundaries ADD CONSTRAINT region_boundaries_region_level_code_key UNIQUE (region_level, code);
ALTER TABLE ONLY public.resolution_jobs ADD CONSTRAINT resolution_jobs_import_record_id_fkey FOREIGN KEY (import_record_id) REFERENCES public.import_records(id) ON DELETE CASCADE;
ALTER TABLE ONLY public.resolution_jobs ADD CONSTRAINT resolution_jobs_pkey PRIMARY KEY (id);
ALTER TABLE ONLY public.resolution_jobs ADD CONSTRAINT resolution_jobs_place_id_fkey FOREIGN KEY (place_id) REFERENCES public.places(id) ON DELETE CASCADE;
CREATE INDEX event_publication_by_completion_date_idx ON public.event_publication USING btree (completion_date);
CREATE INDEX event_publication_serialized_event_hash_idx ON public.event_publication USING hash (serialized_event);
CREATE INDEX idx_cities_asciiname_trgm ON public.cities USING gin (asciiname public.gin_trgm_ops);
CREATE INDEX idx_cities_geom ON public.cities USING gist (geom);
CREATE INDEX idx_cities_name_trgm ON public.cities USING gin (name public.gin_trgm_ops);
CREATE INDEX idx_cities_population ON public.cities USING btree (population DESC);
CREATE INDEX idx_import_records_batch_id ON public.import_records USING btree (batch_id);
CREATE INDEX idx_import_records_user_cid ON public.import_records USING btree (user_id, google_cid) WHERE (google_cid IS NOT NULL);
CREATE INDEX idx_place_memberships_user_list ON public.place_memberships USING btree (user_id, list_name);
CREATE INDEX idx_place_visit_state_user_status ON public.place_visit_state USING btree (user_id, status);
CREATE INDEX idx_places_canonical_name_trgm ON public.places USING gin (canonical_name public.gin_trgm_ops);
CREATE INDEX idx_places_city_name_trgm ON public.places USING gin (city_name public.gin_trgm_ops);
CREATE INDEX idx_places_geog ON public.places USING gist (((geom)::public.geography));
CREATE INDEX idx_places_geom ON public.places USING gist (geom);
CREATE INDEX idx_places_user_id ON public.places USING btree (user_id);
CREATE INDEX idx_region_boundaries_geog ON public.region_boundaries USING gist (((geom)::public.geography));
CREATE INDEX idx_region_boundaries_geom ON public.region_boundaries USING gist (geom);
CREATE INDEX idx_region_boundaries_name_trgm ON public.region_boundaries USING gin (name public.gin_trgm_ops);
CREATE INDEX idx_region_boundaries_simplified_geom ON public.region_boundaries USING gist (simplified_geom);
CREATE INDEX idx_resolution_jobs_pending_queue ON public.resolution_jobs USING btree (next_run_at) WHERE (status = 'PENDING'::text);
CREATE INDEX idx_resolution_jobs_retryable ON public.resolution_jobs USING btree (user_id, updated_at) WHERE (outcome = 'TRANSPORT_FAILURE'::text);
CREATE INDEX idx_resolution_jobs_type_status_next_run ON public.resolution_jobs USING btree (job_type, status, next_run_at) WHERE (status = ANY (ARRAY['PENDING'::text, 'FAILED'::text]));
CREATE UNIQUE INDEX uq_places_user_google_cid ON public.places USING btree (user_id, google_cid) WHERE (google_cid IS NOT NULL);
CREATE UNIQUE INDEX uq_places_user_google_place_id ON public.places USING btree (user_id, google_place_id) WHERE (google_place_id IS NOT NULL);
CREATE UNIQUE INDEX uq_resolution_jobs_active_enrichment ON public.resolution_jobs USING btree (user_id, place_id) WHERE ((job_type = 'OPEN_CATALOG_ENRICH'::text) AND (status = ANY (ARRAY['PENDING'::text, 'IN_PROGRESS'::text, 'FAILED'::text])));
CREATE FUNCTION public.compute_region_focus_bbox() RETURNS trigger
LANGUAGE plpgsql
AS $$
DECLARE
bbox RECORD;
BEGIN
IF NEW.simplified_geom IS NULL OR ST_IsEmpty(NEW.simplified_geom) THEN
NEW.focus_min_lng := NULL;
NEW.focus_min_lat := NULL;
NEW.focus_max_lng := NULL;
NEW.focus_max_lat := NULL;
RETURN NEW;
END IF;
IF ST_NumGeometries(NEW.simplified_geom) <= 1 THEN
NEW.focus_min_lng := ST_XMin(NEW.simplified_geom);
NEW.focus_min_lat := ST_YMin(NEW.simplified_geom);
NEW.focus_max_lng := ST_XMax(NEW.simplified_geom);
NEW.focus_max_lat := ST_YMax(NEW.simplified_geom);
RETURN NEW;
END IF;
WITH parts AS (
SELECT (ST_Dump(NEW.simplified_geom)).geom AS part_geom
),
ranked AS (
SELECT
part_geom,
ST_Centroid(part_geom)::geography AS part_centroid,
ROW_NUMBER() OVER (ORDER BY ST_Area(part_geom::geography) DESC) AS rn
FROM parts
),
primary_part AS (
SELECT part_centroid AS main_centroid FROM ranked WHERE rn = 1
),
clustered AS (
SELECT ST_Collect(r.part_geom) AS focused_geom
FROM ranked r
CROSS JOIN primary_part pp
WHERE r.rn = 1
OR ST_DWithin(r.part_centroid, pp.main_centroid, 2000000.0)
)
SELECT
ST_XMin(focused_geom) AS min_lng,
ST_YMin(focused_geom) AS min_lat,
ST_XMax(focused_geom) AS max_lng,
ST_YMax(focused_geom) AS max_lat
INTO bbox
FROM clustered;
NEW.focus_min_lng := COALESCE(bbox.min_lng, ST_XMin(NEW.simplified_geom));
NEW.focus_min_lat := COALESCE(bbox.min_lat, ST_YMin(NEW.simplified_geom));
NEW.focus_max_lng := COALESCE(bbox.max_lng, ST_XMax(NEW.simplified_geom));
NEW.focus_max_lat := COALESCE(bbox.max_lat, ST_YMax(NEW.simplified_geom));
RETURN NEW;
END;
$$;
CREATE TRIGGER trg_region_boundaries_focus_bbox BEFORE INSERT OR UPDATE OF simplified_geom ON public.region_boundaries FOR EACH ROW EXECUTE FUNCTION public.compute_region_focus_bbox();
