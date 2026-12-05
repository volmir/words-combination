"""Read-only evidence validation for owned hints. Never authors human decisions.

The owner act and the separate, per-text human audit are trust inputs, not
outputs of a build. Hashes bind them to bytes; they do not prove authorship or
replace a person's assessment. See docs/OWN_HINTS_VERIFICATION.md.
"""
from datetime import date
import hashlib
import json
import re

from tools.owned_hints import sha, targets

PLACEHOLDER = '<ЛИЦЕНЗИЯ — решает владелец>'
CONFIRMATIONS = ('owner_reviewed_all_39', 'owner_confirms_rights',
                 'owner_approves_exact_texts', 'owner_approves_cc0_dedication')


def exact(actual, expected):
    # JSON equality must distinguish true from 1 and counts from floats.
    return json.dumps(actual, sort_keys=True) == json.dumps(expected, sort_keys=True)


def decode_json(raw, label):
    def unique(pairs):
        result = {}
        for key, value in pairs:
            if key in result:
                raise ValueError('Duplicate evidence field: ' + key)
            result[key] = value
        return result
    try:
        return json.loads(raw, object_pairs_hook=unique)
    except (UnicodeError, json.JSONDecodeError) as error:
        raise ValueError('Invalid evidence JSON: ' + label) from error


def read_json(path):
    return decode_json(path.read_bytes(), path.name)


def calendar_date(value):
    if not isinstance(value, str) or not re.fullmatch(r'[0-9]{4}-[0-9]{2}-[0-9]{2}', value):
        raise ValueError('Expected calendar date YYYY-MM-DD')
    return date.fromisoformat(value)


def evidence_version(bindings):
    if bindings is None:
        return 1
    return 3 if 'payload_inputs_sha256' in bindings else 2


def owner_decision(candidate_path, campaign_path, *, approval_path=None,
                   candidate_name='docs/owned_hints.json', bindings=None):
    """None for absent/exact unsigned template; otherwise validate the whole act.

    Version 2 binds the dictionary and lexical index from the source contract.
    Version 3 also binds the campaign ID and the three-campaign payload digest.
    """
    path = approval_path or candidate_path.parent / 'OWN_HINTS_OWNER_APPROVAL.json'
    if not path.exists():
        return None
    value = read_json(path)
    roles = targets(read_json(campaign_path))
    confirmations = CONFIRMATIONS if bindings is None else ('owner_reviewed_all_texts', *CONFIRMATIONS[1:])
    expected = dict(schema='owned-hints-owner-approval', version=evidence_version(bindings),
                    candidate_path=candidate_name, candidate_sha256=sha(candidate_path),
                    campaign_sha256=sha(campaign_path), expected_unique_hints=len(roles),
                    expected_role_bindings=sum(map(len, roles.values())), license='CC0-1.0',
                    approved_on=None, decision='pending', **dict.fromkeys(confirmations, False),
                    **(bindings or {}))
    if exact(value, expected):
        return None
    if not isinstance(value, dict):
        raise ValueError('Invalid owner approval')
    calendar_date(value.get('approved_on'))
    expected.update(decision='approved', approved_on=value['approved_on'],
                    **dict.fromkeys(confirmations, True))
    if not exact(value, expected):
        raise ValueError('Owner approval does not match exact candidate/campaign/schema/confirmations')
    candidate = read_json(candidate_path)
    entries = candidate['entries']
    if len(entries) != len(roles) or not exact({e['word']: e['roles'] for e in entries}, roles):
        raise ValueError('Owner approval requires all texts and role bindings')
    return dict(approval_sha256=sha(path), approved_on=value['approved_on'],
                candidate_sha256=sha(candidate_path), campaign_sha256=sha(campaign_path))


def publication_fields(candidate_path, campaign_path, decision, *, audit_path=None,
                       bindings=None, database_sha=None):
    """Derive flags from both independent evidence files, never manifest flags."""
    result = dict(audit=dict(passed=False),
                  rights_review=dict(passed=False, status='pending-owner-approval', replacement_required=False),
                  own_license='CC0-1.0' if decision else PLACEHOLDER,
                  publication_status='draft-not-for-public-release')
    if decision is not None:
        result['rights_review'].update(status='pending-manual-audit', **decision)
    path = audit_path or candidate_path.parent / 'OWN_HINTS_MANUAL_AUDIT.json'
    if not path.exists():
        return result
    if decision is None:
        raise ValueError('Human audit requires a valid owner approval first')
    value = read_json(path)
    if not isinstance(value, dict) or not isinstance(value.get('reviewer'), str) or not value['reviewer'].strip():
        raise ValueError('Human audit requires a named reviewer')
    reviewed = calendar_date(value.get('reviewed_on'))
    if reviewed < calendar_date(decision['approved_on']):
        raise ValueError('Human audit predates owner approval')
    entries = read_json(candidate_path)['entries']
    rows = [dict(word=e['word'], hint_sha256=hashlib.sha256(e['hint'].encode('utf-8')).hexdigest(),
                 quality='pass', originality='pass', correctness='pass', no_answer_leak='pass')
            for e in entries]
    expected = dict(schema='owned-hints-human-audit', version=evidence_version(bindings),
                    reviewer=value['reviewer'],
                    reviewed_on=value['reviewed_on'], candidate_sha256=sha(candidate_path),
                    campaign_sha256=sha(campaign_path), database_sha256=database_sha if bindings is not None else value.get('database_sha256'),
                    owner_approval_sha256=decision['approval_sha256'], checked=len(rows), bad=0, entries=rows, **(bindings or {}))
    if not isinstance(value.get('database_sha256'), str) or not re.fullmatch('[0-9a-f]{64}', value['database_sha256']):
        raise ValueError('Invalid historical package evidence')
    if not exact(value, expected):
        raise ValueError('Human audit must cover exact package, all texts and zero problems')
    result['audit'] = dict(passed=True, checked=len(rows), bad=0, reviewer=value['reviewer'],
                           reviewed_on=value['reviewed_on'],
                           candidate_sha256=sha(candidate_path), campaign_sha256=sha(campaign_path),
                           owner_approval_sha256=decision['approval_sha256'], report_sha256=sha(path))
    result['rights_review'].update(passed=True, status='approved')
    result['publication_status'] = 'approved'
    return result
